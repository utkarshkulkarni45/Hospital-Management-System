package com.utkarsh.hms.appointment.service;

import com.utkarsh.hms.appointment.dto.AppointmentResponse;
import com.utkarsh.hms.appointment.dto.BookAppointmentRequest;
import com.utkarsh.hms.appointment.dto.CancelRequest;
import com.utkarsh.hms.appointment.dto.RescheduleRequest;
import com.utkarsh.hms.appointment.entity.Appointment;
import com.utkarsh.hms.appointment.entity.AppointmentStatus;
import com.utkarsh.hms.appointment.repository.AppointmentRepository;
import com.utkarsh.hms.audit.AuditService;
import com.utkarsh.hms.auth.security.AccessControl;
import com.utkarsh.hms.auth.security.AuthPrincipal;
import com.utkarsh.hms.billing.service.BillingService;
import com.utkarsh.hms.common.PageResponse;
import com.utkarsh.hms.common.Role;
import com.utkarsh.hms.common.exception.ApiRequestException;
import com.utkarsh.hms.doctor.entity.Doctor;
import com.utkarsh.hms.doctor.repository.DoctorRepository;
import com.utkarsh.hms.patient.entity.Patient;
import com.utkarsh.hms.patient.repository.PatientRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Booking is the transactional core of the system. Three layers stop a double
 * booking, in this order:
 *
 * <ol>
 *   <li>the shared slot rules reject a slot that is not workable at all;</li>
 *   <li>{@code SELECT ... FOR UPDATE} on the live row serialises contenders;</li>
 *   <li>the unique constraint {@code (doctor_id, slot_start, active_status)} is the
 *       safety net that holds even if the lock is bypassed.</li>
 * </ol>
 */
@Service
public class AppointmentService {

    private static final Logger log = LoggerFactory.getLogger(AppointmentService.class);

    /** A patient must give this much notice to cancel or move their own visit. */
    static final Duration PATIENT_CHANGE_LEAD = Duration.ofHours(24);

    private final AppointmentRepository appointmentRepository;
    private final PatientRepository patientRepository;
    private final DoctorRepository doctorRepository;
    private final SlotService slotService;
    private final AccessControl accessControl;
    private final BillingService billingService;
    private final AuditService auditService;
    private final Clock clock;

    public AppointmentService(AppointmentRepository appointmentRepository,
                              PatientRepository patientRepository,
                              DoctorRepository doctorRepository,
                              SlotService slotService,
                              AccessControl accessControl,
                              BillingService billingService,
                              AuditService auditService,
                              Clock clock) {
        this.appointmentRepository = appointmentRepository;
        this.patientRepository = patientRepository;
        this.doctorRepository = doctorRepository;
        this.slotService = slotService;
        this.accessControl = accessControl;
        this.billingService = billingService;
        this.auditService = auditService;
        this.clock = clock;
    }

    @Transactional
    public AppointmentResponse book(BookAppointmentRequest request) {
        AuthPrincipal caller = accessControl.currentPrincipal();
        Patient patient = resolvePatientForBooking(caller, request.patientId());
        Doctor doctor = doctorRepository.findById(request.doctorId())
                .orElseThrow(() -> ApiRequestException.notFound("Doctor " + request.doctorId() + " not found"));

        // Rule 1: the slot must be a slot the doctor can actually be seen at.
        LocalDateTime slotEnd = slotService.requireBookable(doctor, request.slotStart());
        rejectPatientConflict(patient, request.slotStart(), slotEnd);
        rejectSameVisitAlreadyBooked(patient, doctor, request.slotStart());

        // Rule 2: serialise concurrent contenders for this exact doctor and slot.
        if (appointmentRepository.findLiveBookingWithLock(doctor.getId(), request.slotStart()).isPresent()) {
            throw ApiRequestException.conflict("This slot is already booked");
        }

        Appointment appointment = new Appointment();
        appointment.setDoctor(doctor);
        appointment.setPatient(patient);
        appointment.setSlotStart(request.slotStart());
        appointment.setSlotEnd(slotEnd);
        appointment.setStatus(AppointmentStatus.SCHEDULED);
        appointment.setReason(request.reason());
        appointment.setCreatedByUserId(caller.userId());

        try {
            // Rule 3: flush now so the unique constraint answers 409 inside this
            // transaction rather than surfacing as a 500 at commit time.
            appointmentRepository.saveAndFlush(appointment);
        } catch (DataIntegrityViolationException ex) {
            log.warn("Slot {} for doctor {} lost a booking race", request.slotStart(), doctor.getId());
            throw ApiRequestException.conflict("This slot was booked by someone else, please pick another one");
        }
        return toResponse(appointment);
    }

    @Transactional
    public AppointmentResponse cancel(Long appointmentId, CancelRequest request) {
        Appointment appointment = lockForChange(appointmentId);
        AuthPrincipal caller = accessControl.currentPrincipal();
        if (caller.role() == Role.PATIENT) {
            requireOwnPatient(appointment);
            requireEnoughNotice(appointment);
        }
        if (!appointment.isLive()) {
            throw ApiRequestException.conflict("This appointment is already " + appointment.getStatus());
        }
        appointment.setStatus(AppointmentStatus.CANCELLED);
        appointment.setCancelledByUserId(caller.userId());
        appointment.setCancelReason(request.reason());
        auditService.record("WRITE", "APPOINTMENT", String.valueOf(appointmentId),
                "Cancelled by " + caller.role());
        return toResponse(appointment);
    }

    @Transactional
    public AppointmentResponse reschedule(Long appointmentId, RescheduleRequest request) {
        Appointment appointment = lockForChange(appointmentId);
        AuthPrincipal caller = accessControl.currentPrincipal();
        if (caller.role() == Role.PATIENT) {
            requireOwnPatient(appointment);
            requireEnoughNotice(appointment);
        }
        if (!appointment.isLive()) {
            throw ApiRequestException.conflict("Only a scheduled appointment can be rescheduled");
        }
        if (appointment.getSlotStart().equals(request.slotStart())) {
            throw ApiRequestException.badRequest("The appointment is already at that time");
        }

        // The old row still holds its slot, and moving it must not land on another
        // patient's booking, so both the target and the source are locked.
        LocalDateTime newEnd = slotService.requireBookable(appointment.getDoctor(), request.slotStart());
        if (appointmentRepository.findLiveBookingWithLock(appointment.getDoctor().getId(), request.slotStart())
                .isPresent()) {
            throw ApiRequestException.conflict("The new slot is already booked");
        }
        rejectPatientConflict(appointment.getPatient(), request.slotStart(), newEnd, appointmentId);

        LocalDateTime previousStart = appointment.getSlotStart();
        appointment.setSlotStart(request.slotStart());
        appointment.setSlotEnd(newEnd);
        appointment.setReason(request.reason());
        try {
            appointmentRepository.saveAndFlush(appointment);
        } catch (DataIntegrityViolationException ex) {
            throw ApiRequestException.conflict("The new slot was taken while you were rescheduling");
        }
        auditService.record("WRITE", "APPOINTMENT", String.valueOf(appointmentId),
                "Moved from " + previousStart + " to " + request.slotStart());
        return toResponse(appointment);
    }

    /** Ends the visit and raises the invoice in the same transaction, so a completed visit is never unbilled. */
    @Transactional
    public AppointmentResponse complete(Long appointmentId) {
        Appointment appointment = lockForChange(appointmentId);
        if (appointment.getStatus() != AppointmentStatus.SCHEDULED) {
            throw ApiRequestException.conflict("This appointment is already " + appointment.getStatus());
        }
        if (appointment.getSlotEnd().isAfter(LocalDateTime.now(clock))) {
            throw ApiRequestException.badRequest("A visit can only be closed once its slot has ended");
        }
        appointment.setStatus(AppointmentStatus.COMPLETED);
        billingService.createForVisit(appointment);
        return toResponse(appointment);
    }

    @Transactional
    public AppointmentResponse markNoShow(Long appointmentId) {
        Appointment appointment = lockForChange(appointmentId);
        if (!appointment.isLive()) {
            throw ApiRequestException.conflict("This appointment is already " + appointment.getStatus());
        }
        appointment.setStatus(AppointmentStatus.NO_SHOW);
        return toResponse(appointment);
    }

    @Transactional(readOnly = true)
    public List<AppointmentResponse> daySheet(Long doctorId, LocalDate date) {
        requireDoctorVisibility(doctorId);
        return appointmentRepository
                .findByDoctorIdAndSlotStartBetweenAndStatusOrderBySlotStartAsc(
                        doctorId, date.atStartOfDay(), date.plusDays(1).atStartOfDay(),
                        AppointmentStatus.SCHEDULED)
                .stream()
                .map(this::toResponse)
                .toList();
    }

    @Transactional(readOnly = true)
    public PageResponse<AppointmentResponse> search(Long patientId, Long doctorId, AppointmentStatus status,
                                                   LocalDate from, LocalDate to, Pageable pageable) {
        AuthPrincipal caller = accessControl.currentPrincipal();
        Long forcedPatientId = patientId;
        Long forcedDoctorId = doctorId;
        if (caller.role() == Role.PATIENT) {
            if (patientId != null && !patientId.equals(accessControl.currentPatient().getId())) {
                throw ApiRequestException.forbidden("Patients can only list their own appointments");
            }
            forcedPatientId = accessControl.currentPatient().getId();
        } else if (caller.role() == Role.DOCTOR) {
            if (doctorId != null && !doctorId.equals(accessControl.currentDoctor().getId())) {
                throw ApiRequestException.forbidden("Doctors can only list their own appointments");
            }
            forcedDoctorId = accessControl.currentDoctor().getId();
        }
        return PageResponse.of(appointmentRepository.findAll(
                AppointmentSpecifications.filtered(forcedPatientId, forcedDoctorId, status,
                        from == null ? null : from.atStartOfDay(),
                        to == null ? null : to.plusDays(1).atStartOfDay()),
                pageable), this::toResponse);
    }

    @Transactional(readOnly = true)
    public AppointmentResponse detail(Long appointmentId) {
        Appointment appointment = appointmentRepository.findById(appointmentId)
                .orElseThrow(() -> ApiRequestException.notFound("Appointment " + appointmentId + " not found"));
        if (!accessControl.canReadPatient(appointment.getPatient().getId())) {
            throw ApiRequestException.forbidden("This appointment belongs to another patient");
        }
        return toResponse(appointment);
    }

    private Appointment lockForChange(Long appointmentId) {
        return appointmentRepository.findByIdWithLock(appointmentId)
                .orElseThrow(() -> ApiRequestException.notFound("Appointment " + appointmentId + " not found"));
    }

    private Patient resolvePatientForBooking(AuthPrincipal caller, Long requestedPatientId) {
        if (caller.role() == Role.PATIENT) {
            return accessControl.currentPatient();
        }
        if (caller.role() == Role.DOCTOR) {
            throw ApiRequestException.forbidden("Only the patient or the reception desk can book a visit");
        }
        if (requestedPatientId == null) {
            throw ApiRequestException.badRequest("patientId is required when booking for a patient");
        }
        return patientRepository.findById(requestedPatientId)
                .orElseThrow(() -> ApiRequestException.notFound("Patient " + requestedPatientId + " not found"));
    }

    /** A patient cannot be in two rooms at once, whatever the doctor. */
    private void rejectPatientConflict(Patient patient, LocalDateTime start, LocalDateTime end) {
        rejectPatientConflict(patient, start, end, null);
    }

    private void rejectPatientConflict(Patient patient, LocalDateTime start, LocalDateTime end,
                                      Long ignoreAppointmentId) {
        List<Appointment> sameDay = appointmentRepository.findByPatientIdAndSlotStartBetweenAndStatus(
                patient.getId(), start.toLocalDate().atStartOfDay(),
                start.toLocalDate().plusDays(1).atStartOfDay(), AppointmentStatus.SCHEDULED);
        boolean clashes = sameDay.stream()
                .filter(existing -> !existing.getId().equals(ignoreAppointmentId))
                .anyMatch(existing -> start.isBefore(existing.getSlotEnd()) && end.isAfter(existing.getSlotStart()));
        if (clashes) {
            throw ApiRequestException.conflict("This patient already has an appointment at that time");
        }
    }

    private void rejectSameVisitAlreadyBooked(Patient patient, Doctor doctor, LocalDateTime slotStart) {
        LocalDate date = slotStart.toLocalDate();
        if (appointmentRepository.existsByPatientIdAndDoctorIdAndSlotStartBetweenAndStatus(
                patient.getId(), doctor.getId(), date.atStartOfDay(), date.plusDays(1).atStartOfDay(),
                AppointmentStatus.SCHEDULED)) {
            throw ApiRequestException.conflict(
                    "This patient is already scheduled with this doctor on " + date);
        }
    }

    private void requireOwnPatient(Appointment appointment) {
        if (!appointment.getPatient().getId().equals(accessControl.currentPatient().getId())) {
            throw ApiRequestException.forbidden("This appointment belongs to another patient");
        }
    }

    private void requireEnoughNotice(Appointment appointment) {
        LocalDateTime notice = appointment.getSlotStart().minus(PATIENT_CHANGE_LEAD);
        if (LocalDateTime.now(clock).isAfter(notice)) {
            throw ApiRequestException.forbidden(
                    "A patient must give " + PATIENT_CHANGE_LEAD.toHours() + " hours notice to change a visit, "
                            + "please call the reception desk");
        }
    }

    private void requireDoctorVisibility(Long doctorId) {
        AuthPrincipal caller = accessControl.currentPrincipal();
        if (caller.role() == Role.DOCTOR && !doctorId.equals(accessControl.currentDoctor().getId())) {
            throw ApiRequestException.forbidden("Doctors can only open their own day sheet");
        }
    }

    private AppointmentResponse toResponse(Appointment appointment) {
        return new AppointmentResponse(
                appointment.getId(),
                appointment.getDoctor().getId(),
                appointment.getDoctor().getName(),
                appointment.getDoctor().getSpecialization(),
                appointment.getPatient().getId(),
                appointment.getPatient().getName(),
                appointment.getSlotStart(),
                appointment.getSlotEnd(),
                appointment.getStatus(),
                appointment.getReason(),
                appointment.getCreatedAt(),
                appointment.isLive() && appointment.getSlotEnd().isAfter(LocalDateTime.now(clock)));
    }
}
