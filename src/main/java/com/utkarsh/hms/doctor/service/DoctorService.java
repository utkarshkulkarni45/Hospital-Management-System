package com.utkarsh.hms.doctor.service;

import com.utkarsh.hms.appointment.entity.Appointment;
import com.utkarsh.hms.appointment.entity.AppointmentStatus;
import com.utkarsh.hms.appointment.repository.AppointmentRepository;
import com.utkarsh.hms.auth.entity.User;
import com.utkarsh.hms.auth.security.AccessControl;
import com.utkarsh.hms.auth.security.AuthPrincipal;
import com.utkarsh.hms.common.PageResponse;
import com.utkarsh.hms.common.Role;
import com.utkarsh.hms.common.exception.ApiRequestException;
import com.utkarsh.hms.doctor.dto.DoctorRequest;
import com.utkarsh.hms.doctor.dto.DoctorResponse;
import com.utkarsh.hms.doctor.dto.LeaveRequest;
import com.utkarsh.hms.doctor.dto.LeaveResponse;
import com.utkarsh.hms.doctor.dto.ScheduleRequest;
import com.utkarsh.hms.doctor.dto.ScheduleResponse;
import com.utkarsh.hms.doctor.entity.Doctor;
import com.utkarsh.hms.doctor.entity.DoctorLeave;
import com.utkarsh.hms.doctor.entity.DoctorSchedule;
import com.utkarsh.hms.doctor.repository.DoctorLeaveRepository;
import com.utkarsh.hms.doctor.repository.DoctorRepository;
import com.utkarsh.hms.doctor.repository.DoctorScheduleRepository;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;

@Service
public class DoctorService {

    private final DoctorRepository doctorRepository;
    private final DoctorScheduleRepository scheduleRepository;
    private final DoctorLeaveRepository leaveRepository;
    private final AppointmentRepository appointmentRepository;
    private final AccessControl accessControl;
    private final Clock clock;

    public DoctorService(DoctorRepository doctorRepository,
                         DoctorScheduleRepository scheduleRepository,
                         DoctorLeaveRepository leaveRepository,
                         AppointmentRepository appointmentRepository,
                         AccessControl accessControl,
                         Clock clock) {
        this.doctorRepository = doctorRepository;
        this.scheduleRepository = scheduleRepository;
        this.leaveRepository = leaveRepository;
        this.appointmentRepository = appointmentRepository;
        this.accessControl = accessControl;
        this.clock = clock;
    }

    /** The login account is created first, so a doctor profile is never left without one. */
    @Transactional
    public DoctorResponse create(DoctorRequest request, User user) {
        if (doctorRepository.existsByRegistrationNumberIgnoreCase(request.registrationNumber())) {
            throw ApiRequestException.conflict("A doctor with that registration number already exists");
        }
        Doctor doctor = new Doctor();
        doctor.setUser(user);
        copy(request, doctor);
        return toResponse(doctorRepository.save(doctor), List.of());
    }

    @Transactional
    public DoctorResponse update(Long doctorId, DoctorRequest request) {
        requireAdmin();
        Doctor doctor = find(doctorId);
        copy(request, doctor);
        return toResponse(doctorRepository.save(doctor), schedulesOf(doctorId));
    }

    @Transactional(readOnly = true)
    public PageResponse<DoctorResponse> search(String term, String specialization, Pageable pageable) {
        // Someone browsing for a doctor must not see doctors who have stopped
        // taking patients; administrators are the only ones who can.
        boolean onlyEnabled = accessControl.currentPrincipal().role() != Role.ADMIN;
        return PageResponse.of(doctorRepository.findAll(
                DoctorSpecifications.matching(term, specialization, onlyEnabled), pageable),
                doctor -> toResponse(doctor, null));
    }

    @Transactional(readOnly = true)
    public DoctorResponse detail(Long doctorId) {
        return toResponse(find(doctorId), schedulesOf(doctorId));
    }

    /**
     * Two overlapping working blocks for the same weekday would generate the same
     * slot twice, so the overlap is rejected here instead of being papered over at
     * booking time.
     */
    @Transactional
    public DoctorResponse addSchedule(Long doctorId, ScheduleRequest request) {
        Doctor doctor = editableDoctor(doctorId);
        if (!request.endTime().isAfter(request.startTime())) {
            throw ApiRequestException.badRequest("endTime must be later than startTime");
        }
        List<DoctorSchedule> existing =
                scheduleRepository.findByDoctorIdAndDayOfWeek(doctor.getId(), request.dayOfWeek());
        for (DoctorSchedule block : existing) {
            if (request.startTime().isBefore(block.getEndTime()) && request.endTime().isAfter(block.getStartTime())) {
                throw ApiRequestException.conflict("Overlaps " + block.getStartTime() + "-" + block.getEndTime()
                        + " on " + request.dayOfWeek());
            }
        }
        scheduleRepository.save(new DoctorSchedule(doctor, request.dayOfWeek(), request.startTime(),
                request.endTime()));
        return toResponse(doctor, schedulesOf(doctorId));
    }

    @Transactional
    public DoctorResponse removeSchedule(Long doctorId, Long scheduleId) {
        Doctor doctor = editableDoctor(doctorId);
        DoctorSchedule schedule = scheduleRepository.findById(scheduleId)
                .orElseThrow(() -> ApiRequestException.notFound("Schedule " + scheduleId + " not found"));
        if (!schedule.getDoctor().getId().equals(doctor.getId())) {
            throw ApiRequestException.badRequest("That schedule belongs to another doctor");
        }
        if (hasFutureBooking(doctor, schedule.getDayOfWeek(), schedule.getStartTime(), schedule.getEndTime())) {
            throw ApiRequestException.conflict(
                    "This block still has future appointments, cancel them first");
        }
        scheduleRepository.delete(schedule);
        return toResponse(doctor, schedulesOf(doctorId));
    }

    /**
     * Leave is refused when it would cover a slot a patient is already booked
     * into, because the alternative is a silently stranded appointment.
     */
    @Transactional
    public LeaveResponse addLeave(Long doctorId, LeaveRequest request) {
        Doctor doctor = editableDoctor(doctorId);
        if (!request.endTime().isAfter(request.startTime())) {
            throw ApiRequestException.badRequest("endTime must be later than startTime");
        }
        LocalDateTime windowStart = request.leaveDate().atTime(request.startTime());
        LocalDateTime windowEnd = request.leaveDate().atTime(request.endTime());
        if (windowEnd.isBefore(LocalDateTime.now(clock))) {
            throw ApiRequestException.badRequest("Leave cannot be recorded in the past");
        }
        List<DoctorLeave> sameDay =
                leaveRepository.findByDoctorIdAndLeaveDateAndApprovedTrue(doctor.getId(), request.leaveDate());
        boolean clashesWithLeave = sameDay.stream().anyMatch(existing ->
                request.startTime().isBefore(existing.getEndTime()) && request.endTime().isAfter(existing.getStartTime()));
        if (clashesWithLeave) {
            throw ApiRequestException.conflict("An approved leave already covers part of that window");
        }
        List<Appointment> affected = appointmentRepository
                .findByDoctorIdAndSlotStartBetweenAndStatusOrderBySlotStartAsc(
                        doctor.getId(), windowStart, windowEnd, AppointmentStatus.SCHEDULED)
                .stream()
                .filter(appointment -> appointment.getSlotEnd().isAfter(windowStart)
                        && appointment.getSlotStart().isBefore(windowEnd))
                .toList();
        if (!affected.isEmpty()) {
            throw ApiRequestException.conflict(affected.size()
                    + " appointment(s) are already booked in that window, cancel or move them first");
        }
        DoctorLeave leave = new DoctorLeave(doctor, request.leaveDate(), request.startTime(), request.endTime(),
                request.reason(), LocalDateTime.now(clock));
        return toLeaveResponse(leaveRepository.save(leave));
    }

    @Transactional
    public void cancelLeave(Long doctorId, Long leaveId) {
        editableDoctor(doctorId);
        DoctorLeave leave = leaveRepository.findById(leaveId)
                .orElseThrow(() -> ApiRequestException.notFound("Leave " + leaveId + " not found"));
        if (!leave.getDoctor().getId().equals(doctorId)) {
            throw ApiRequestException.badRequest("That leave belongs to another doctor");
        }
        leaveRepository.delete(leave);
    }

    @Transactional(readOnly = true)
    public List<LeaveResponse> leaves(Long doctorId, LocalDate from, LocalDate to) {
        AuthPrincipal caller = accessControl.currentPrincipal();
        if (caller.role() == Role.DOCTOR && !accessControl.isSelfDoctor(doctorId)) {
            throw ApiRequestException.forbidden("Doctors can only list their own leave");
        }
        if (caller.role() == Role.PATIENT) {
            throw ApiRequestException.forbidden("Leave dates are not published to patients");
        }
        LocalDate start = from == null ? LocalDate.now(clock) : from;
        LocalDate end = to == null ? start.plusMonths(1) : to;
        if (end.isBefore(start)) {
            throw ApiRequestException.badRequest("to must not be earlier than from");
        }
        return leaveRepository.findByDoctorIdAndLeaveDateBetweenOrderByLeaveDateAsc(doctorId, start, end).stream()
                .map(this::toLeaveResponse)
                .toList();
    }

    @Transactional
    public DoctorResponse setEnabled(Long doctorId, boolean enabled) {
        requireAdmin();
        Doctor doctor = find(doctorId);
        doctor.setEnabled(enabled);
        return toResponse(doctorRepository.save(doctor), schedulesOf(doctorId));
    }

    private Doctor editableDoctor(Long doctorId) {
        AuthPrincipal caller = accessControl.currentPrincipal();
        Doctor doctor = find(doctorId);
        if (caller.role() == Role.ADMIN) {
            return doctor;
        }
        if (caller.role() == Role.DOCTOR && doctor.getId().equals(accessControl.currentDoctor().getId())) {
            return doctor;
        }
        throw ApiRequestException.forbidden("Only an administrator or the doctor themselves can do this");
    }

    private boolean hasFutureBooking(Doctor doctor, java.time.DayOfWeek day, LocalTime from, LocalTime to) {
        LocalDate next = LocalDate.now(clock).plusDays(1);
        for (int offset = 0; offset < 8; offset++) {
            LocalDate date = next.plusDays(offset);
            if (date.getDayOfWeek() != day) {
                continue;
            }
            if (!appointmentRepository
                    .findByDoctorIdAndSlotStartBetweenAndStatusOrderBySlotStartAsc(
                            doctor.getId(), date.atTime(from), date.atTime(to), AppointmentStatus.SCHEDULED)
                    .isEmpty()) {
                return true;
            }
        }
        return false;
    }

    private Doctor find(Long doctorId) {
        return doctorRepository.findById(doctorId)
                .orElseThrow(() -> ApiRequestException.notFound("Doctor " + doctorId + " not found"));
    }

    private List<DoctorSchedule> schedulesOf(Long doctorId) {
        return scheduleRepository.findByDoctorIdOrderByDayOfWeekAscStartTimeAsc(doctorId);
    }

    private void requireAdmin() {
        if (accessControl.currentPrincipal().role() != Role.ADMIN) {
            throw ApiRequestException.forbidden("Only an administrator can manage doctor profiles");
        }
    }

    private static void copy(DoctorRequest request, Doctor doctor) {
        doctor.setName(request.name());
        doctor.setSpecialization(request.specialization());
        doctor.setRegistrationNumber(request.registrationNumber());
        doctor.setConsultationMinutes(request.consultationMinutes());
        doctor.setConsultationFee(request.consultationFee());
        doctor.setRoomNumber(request.roomNumber());
    }

    private DoctorResponse toResponse(Doctor doctor, List<DoctorSchedule> schedules) {
        return new DoctorResponse(
                doctor.getId(),
                doctor.getName(),
                doctor.getSpecialization(),
                doctor.getRegistrationNumber(),
                doctor.getConsultationMinutes(),
                doctor.getConsultationFee(),
                doctor.getRoomNumber(),
                doctor.isEnabled(),
                doctor.getUser() != null,
                schedules == null ? List.of() : schedules.stream().map(DoctorService::toScheduleResponse).toList());
    }

    private static ScheduleResponse toScheduleResponse(DoctorSchedule schedule) {
        return new ScheduleResponse(schedule.getId(), schedule.getDayOfWeek(), schedule.getStartTime(),
                schedule.getEndTime());
    }

    private LeaveResponse toLeaveResponse(DoctorLeave leave) {
        return new LeaveResponse(leave.getId(), leave.getLeaveDate(), leave.getStartTime(), leave.getEndTime(),
                leave.getReason(), leave.isApproved());
    }
}
