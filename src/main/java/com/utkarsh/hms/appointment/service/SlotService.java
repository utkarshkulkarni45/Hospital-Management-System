package com.utkarsh.hms.appointment.service;

import com.utkarsh.hms.appointment.dto.SlotDto;
import com.utkarsh.hms.appointment.entity.Appointment;
import com.utkarsh.hms.appointment.entity.AppointmentStatus;
import com.utkarsh.hms.appointment.repository.AppointmentRepository;
import com.utkarsh.hms.common.exception.SlotUnavailableException;
import com.utkarsh.hms.doctor.entity.Doctor;
import com.utkarsh.hms.doctor.entity.DoctorLeave;
import com.utkarsh.hms.doctor.entity.DoctorSchedule;
import com.utkarsh.hms.doctor.repository.DoctorLeaveRepository;
import com.utkarsh.hms.doctor.repository.DoctorScheduleRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.List;

/**
 * The single source of truth for slot rules, shared by the availability feed and
 * the booking path so the two can never drift apart.
 *
 * <p>Working breaks are expressed by the gaps between a doctor's blocks: only
 * time inside a block is ever offered, so 13:00-14:00 is unbookable when the
 * schedule is 09:00-13:00 plus 14:00-17:00.
 */
@Service
public class SlotService {

    private final DoctorScheduleRepository scheduleRepository;
    private final DoctorLeaveRepository leaveRepository;
    private final AppointmentRepository appointmentRepository;
    private final Clock clock;

    public SlotService(DoctorScheduleRepository scheduleRepository,
                       DoctorLeaveRepository leaveRepository,
                       AppointmentRepository appointmentRepository,
                       Clock clock) {
        this.scheduleRepository = scheduleRepository;
        this.leaveRepository = leaveRepository;
        this.appointmentRepository = appointmentRepository;
        this.clock = clock;
    }

    /** Every grid slot for the day, available or explained. Past slots stay listed. */
    @Transactional(readOnly = true)
    public List<SlotDto> slotsFor(Doctor doctor, LocalDate date) {
        int duration = doctor.getConsultationMinutes();
        List<DoctorSchedule> blocks =
                scheduleRepository.findByDoctorIdAndDayOfWeek(doctor.getId(), date.getDayOfWeek());
        if (blocks.isEmpty()) {
            return List.of();
        }
        DayContext context = loadContext(doctor, date);

        List<SlotDto> slots = new ArrayList<>();
        for (DoctorSchedule block : blocks) {
            LocalTime cursor = block.getStartTime();
            while (!cursor.plusMinutes(duration).isAfter(block.getEndTime())) {
                LocalDateTime start = date.atTime(cursor);
                UnavailabilityReason reason = evaluate(doctor, start, duration, context);
                slots.add(new SlotDto(start, start.plusMinutes(duration), reason == null,
                        reason == null ? null : reason.describe(duration), context.appointmentAt(start)));
                cursor = cursor.plusMinutes(duration);
            }
        }
        return slots;
    }

    /**
     * The rule applied before an insert. Throws with the specific reason instead of
     * returning a boolean, so the caller gets a useful 409 message. The return
     * value is the slot end the appointment should store.
     */
    @Transactional(readOnly = true)
    public LocalDateTime requireBookable(Doctor doctor, LocalDateTime start) {
        int duration = doctor.getConsultationMinutes();
        DayContext context = loadContext(doctor, start.toLocalDate());
        UnavailabilityReason reason = evaluate(doctor, start, duration, context);
        if (reason != null) {
            throw new SlotUnavailableException(reason.describe(duration));
        }
        return start.plusMinutes(duration);
    }

    private UnavailabilityReason evaluate(Doctor doctor, LocalDateTime start, int duration, DayContext context) {
        if (!doctor.isEnabled()) {
            return UnavailabilityReason.DOCTOR_UNAVAILABLE;
        }
        if (start.isBefore(LocalDateTime.now(clock))) {
            return UnavailabilityReason.SLOT_IN_THE_PAST;
        }
        DoctorSchedule block = containingBlock(context.blocks(), start.toLocalTime());
        if (block == null) {
            return UnavailabilityReason.NO_WORKING_HOURS;
        }
        long offsetSeconds = start.toLocalTime().toSecondOfDay() - block.getStartTime().toSecondOfDay();
        if (offsetSeconds % (duration * 60L) != 0) {
            return UnavailabilityReason.NOT_ON_GRID;
        }
        LocalDateTime end = start.plusMinutes(duration);
        if (end.isAfter(block.getEndTime().atDate(start.toLocalDate()))) {
            return UnavailabilityReason.SLOT_TOO_LONG;
        }
        if (overlapsAnyLeave(context.leaves(), start, end)) {
            return UnavailabilityReason.ON_LEAVE;
        }
        return overlapsAnyBooking(context.liveAppointments(), start, end)
                ? UnavailabilityReason.ALREADY_BOOKED
                : null;
    }

    private DayContext loadContext(Doctor doctor, LocalDate date) {
        return new DayContext(
                scheduleRepository.findByDoctorIdAndDayOfWeek(doctor.getId(), date.getDayOfWeek()),
                leaveRepository.findByDoctorIdAndLeaveDateAndApprovedTrue(doctor.getId(), date),
                appointmentRepository.findByDoctorIdAndSlotStartBetweenAndStatusOrderBySlotStartAsc(
                        doctor.getId(), date.atStartOfDay(), date.plusDays(1).atStartOfDay(),
                        AppointmentStatus.SCHEDULED));
    }

    private static DoctorSchedule containingBlock(List<DoctorSchedule> blocks, LocalTime time) {
        return blocks.stream()
                .filter(block -> !time.isBefore(block.getStartTime()) && time.isBefore(block.getEndTime()))
                .findFirst()
                .orElse(null);
    }

    private static boolean overlapsAnyLeave(List<DoctorLeave> leaves, LocalDateTime start, LocalDateTime end) {
        return leaves.stream().anyMatch(leave -> {
            LocalDateTime leaveStart = leave.getLeaveDate().atTime(leave.getStartTime());
            LocalDateTime leaveEnd = leave.getLeaveDate().atTime(leave.getEndTime());
            return start.isBefore(leaveEnd) && end.isAfter(leaveStart);
        });
    }

    private static boolean overlapsAnyBooking(List<Appointment> appointments, LocalDateTime start,
                                             LocalDateTime end) {
        return appointments.stream()
                .anyMatch(appointment -> start.isBefore(appointment.getSlotEnd())
                        && end.isAfter(appointment.getSlotStart()));
    }

    /** Blocks, approved leaves and live bookings for one doctor-day, loaded once per call. */
    private record DayContext(List<DoctorSchedule> blocks, List<DoctorLeave> leaves,
                              List<Appointment> liveAppointments) {

        Long appointmentAt(LocalDateTime start) {
            return liveAppointments.stream()
                    .filter(appointment -> appointment.getSlotStart().equals(start))
                    .map(Appointment::getId)
                    .findFirst()
                    .orElse(null);
        }
    }
}
