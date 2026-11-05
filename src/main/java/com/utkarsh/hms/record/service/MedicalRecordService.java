package com.utkarsh.hms.record.service;

import com.utkarsh.hms.appointment.entity.Appointment;
import com.utkarsh.hms.appointment.entity.AppointmentStatus;
import com.utkarsh.hms.appointment.repository.AppointmentRepository;
import com.utkarsh.hms.audit.AuditedRecordAccess;
import com.utkarsh.hms.audit.AuditService;
import com.utkarsh.hms.auth.security.AccessControl;
import com.utkarsh.hms.common.PageResponse;
import com.utkarsh.hms.common.Role;
import com.utkarsh.hms.common.exception.ApiRequestException;
import com.utkarsh.hms.doctor.entity.Doctor;
import com.utkarsh.hms.record.dto.ClinicalNote;
import com.utkarsh.hms.record.dto.CreateRecordRequest;
import com.utkarsh.hms.record.dto.MedicalRecordResponse;
import com.utkarsh.hms.record.dto.UpdateRecordRequest;
import com.utkarsh.hms.record.entity.MedicalRecord;
import com.utkarsh.hms.record.repository.MedicalRecordRepository;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;

/**
 * Clinical notes are written by the doctor who owns the visit and read by that
 * doctor, the patient, and no one else. Every open of a record is written to the
 * audit trail, including reads.
 */
@Service
public class MedicalRecordService {

    private final MedicalRecordRepository recordRepository;
    private final AppointmentRepository appointmentRepository;
    private final AccessControl accessControl;
    private final AuditService auditService;
    private final Clock clock;

    public MedicalRecordService(MedicalRecordRepository recordRepository,
                               AppointmentRepository appointmentRepository,
                               AccessControl accessControl,
                               AuditService auditService,
                               Clock clock) {
        this.recordRepository = recordRepository;
        this.appointmentRepository = appointmentRepository;
        this.accessControl = accessControl;
        this.auditService = auditService;
        this.clock = clock;
    }

    @Transactional
    public MedicalRecordResponse create(CreateRecordRequest request) {
        Doctor doctor = accessControl.currentDoctor();
        Appointment appointment = appointmentRepository.findById(request.appointmentId())
                .orElseThrow(() -> ApiRequestException.notFound(
                        "Appointment " + request.appointmentId() + " not found"));
        if (!appointment.getDoctor().getId().equals(doctor.getId())) {
            throw ApiRequestException.forbidden("Only the doctor on the visit can write its record");
        }
        if (appointment.getStatus() == AppointmentStatus.CANCELLED
                || appointment.getStatus() == AppointmentStatus.NO_SHOW) {
            throw ApiRequestException.conflict("A cancelled or missed visit has no clinical record");
        }
        if (appointment.getSlotStart().isAfter(LocalDateTime.now(clock))) {
            throw ApiRequestException.badRequest("The visit has not started yet");
        }
        if (recordRepository.findByAppointmentId(appointment.getId()).isPresent()) {
            throw ApiRequestException.conflict(
                    "This visit already has a record, edit it instead of creating another");
        }

        MedicalRecord record = new MedicalRecord();
        record.setAppointment(appointment);
        record.setPatient(appointment.getPatient());
        record.setDoctor(doctor);
        record.setRecordedByUserId(accessControl.currentPrincipal().userId());
        copyInto(request, record);
        MedicalRecord saved = recordRepository.save(record);
        auditService.record("WRITE", "MEDICAL_RECORD", String.valueOf(saved.getId()),
                "Created by doctor " + doctor.getId() + " for appointment " + appointment.getId());
        return toResponse(saved);
    }

    /**
     * Editing relies on the row's {@code @Version}, so two doctors open on the same
     * note cannot silently overwrite each other: the loser gets a 409 and reloads.
     * Slots use pessimistic locking instead, because a booking loses by design.
     */
    @Transactional
    @AuditedRecordAccess(action = AuditedRecordAccess.Action.WRITE)
    public MedicalRecordResponse update(Long recordId, UpdateRecordRequest request) {
        MedicalRecord record = readable(recordId);
        if (!record.getDoctor().getId().equals(accessControl.currentDoctor().getId())) {
            throw ApiRequestException.forbidden("Only the writing doctor can edit this record");
        }
        if (!request.expectedVersion().equals(record.getVersion())) {
            throw ApiRequestException.conflict(
                    "This note changed since you opened it, reload it before editing");
        }
        copyInto(request, record);
        // Flush before mapping so the response carries the version the row actually
        // reached; the doctor sends that value back on the next edit.
        return toResponse(recordRepository.saveAndFlush(record));
    }

    @Transactional(readOnly = true)
    @AuditedRecordAccess(action = AuditedRecordAccess.Action.READ)
    public MedicalRecordResponse detail(Long recordId) {
        return toResponse(readable(recordId));
    }

    @Transactional(readOnly = true)
    @AuditedRecordAccess(action = AuditedRecordAccess.Action.READ, resourceType = "PATIENT_HISTORY")
    public PageResponse<MedicalRecordResponse> history(Long patientId, LocalDate since, Pageable pageable) {
        if (!accessControl.canReadPatient(patientId)) {
            throw ApiRequestException.forbidden("This patient is not one of yours");
        }
        requireClinicalReader();
        LocalDateTime from = since == null ? null : since.atStartOfDay();
        return PageResponse.of(from == null
                ? recordRepository.findByPatientIdOrderByCreatedAtDesc(patientId, pageable)
                : recordRepository.findByPatientIdAndCreatedAtGreaterThanEqualOrderByCreatedAtDesc(
                        patientId, from, pageable), this::toResponse);
    }

    private MedicalRecord readable(Long recordId) {
        MedicalRecord record = recordRepository.findById(recordId)
                .orElseThrow(() -> ApiRequestException.notFound("Medical record " + recordId + " not found"));
        if (!accessControl.canReadPatient(record.getPatient().getId())) {
            throw ApiRequestException.forbidden("This record belongs to another patient");
        }
        requireClinicalReader();
        return record;
    }

    /**
     * Admins run the hospital but do not read clinical free text; the audit trail is
     * what they get. This is the strictest workable reading of "a patient sees only
     * their own records, a doctor sees only their own patients".
     */
    private void requireClinicalReader() {
        if (accessControl.currentPrincipal().role() == Role.ADMIN) {
            throw ApiRequestException.forbidden("Clinical notes are not readable by administrators");
        }
    }

    private static void copyInto(ClinicalNote request, MedicalRecord record) {
        record.setVitals(request.vitals());
        record.setDiagnosis(request.diagnosis());
        record.setNotes(request.notes());
        record.setPrescription(request.prescription());
        record.setFollowUpDate(request.followUpDate());
    }

    private MedicalRecordResponse toResponse(MedicalRecord record) {
        return new MedicalRecordResponse(
                record.getId(),
                record.getAppointment().getId(),
                record.getPatient().getId(),
                record.getPatient().getName(),
                record.getDoctor().getId(),
                record.getDoctor().getName(),
                record.getVitals(),
                record.getDiagnosis(),
                record.getNotes(),
                record.getPrescription(),
                record.getFollowUpDate(),
                record.getRecordedByUserId(),
                record.getCreatedAt(),
                record.getUpdatedAt(),
                record.getVersion());
    }
}
