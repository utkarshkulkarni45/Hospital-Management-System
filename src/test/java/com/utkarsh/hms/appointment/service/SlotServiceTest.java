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
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.Instant;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.time.ZoneId;
import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/**
 * Slot generation is where the guide's "hard problem" lives, so every rule in
 * {@link SlotService#evaluate} gets its own case: working blocks, the break
 * between them, grid alignment, duration overflow, leave and existing bookings.
 */
@ExtendWith(MockitoExtension.class)
class SlotServiceTest {

    private static final ZoneId HOSPITAL_ZONE = ZoneId.of("Asia/Kolkata");
    private static final LocalDate WEDNESDAY = LocalDate.of(2026, 11, 4);
    private static final Long DOCTOR_ID = 42L;

    /** Fixed at 09:00 hospital time so "in the past" is deterministic. */
    private static final Clock CLOCK =
            Clock.fixed(Instant.parse("2026-11-04T03:30:00Z"), HOSPITAL_ZONE);

    @Mock
    private DoctorScheduleRepository scheduleRepository;

    @Mock
    private DoctorLeaveRepository leaveRepository;

    @Mock
    private AppointmentRepository appointmentRepository;

    private SlotService slotService;

    @BeforeEach
    void setUp() {
        slotService = new SlotService(scheduleRepository, leaveRepository, appointmentRepository, CLOCK);
    }

    @Test
    @DisplayName("slots are generated per working block and the gap between blocks stays closed")
    void generatesGridInsideBlocksOnly() {
        Doctor doctor = doctor(30, true);
        givenDay(List.of(block("09:00", "13:00"), block("14:00", "17:00")), List.of(), List.of());

        List<SlotDto> slots = slotService.slotsFor(doctor, WEDNESDAY);

        // 4 hours / 30 min = 8 slots, plus 3 hours = 6 slots. The 13:00 break is never offered.
        assertThat(slots).hasSize(14);
        assertThat(slots).extracting(SlotDto::start)
                .doesNotContain(LocalDateTime.of(WEDNESDAY, LocalTime.of(13, 0)),
                        LocalDateTime.of(WEDNESDAY, LocalTime.of(13, 30)));
        assertThat(slots.get(0).start()).isEqualTo(LocalDateTime.of(WEDNESDAY, LocalTime.of(9, 0)));
        assertThat(slots.get(0).end()).isEqualTo(LocalDateTime.of(WEDNESDAY, LocalTime.of(9, 30)));
        assertThat(slots).allMatch(SlotDto::available);
    }

    @Test
    @DisplayName("a doctor with no block on that weekday offers nothing")
    void noBlockMeansNoSlots() {
        Doctor doctor = doctor(30, true);
        when(scheduleRepository.findByDoctorIdAndDayOfWeek(DOCTOR_ID, WEDNESDAY.getDayOfWeek()))
                .thenReturn(List.of());

        assertThat(slotService.slotsFor(doctor, WEDNESDAY)).isEmpty();
    }

    @Test
    @DisplayName("a disabled doctor is explained, not silently hidden")
    void disabledDoctorExplainsEverySlot() {
        Doctor doctor = doctor(30, false);
        givenDay(List.of(block("09:00", "10:00")), List.of(), List.of());

        List<SlotDto> slots = slotService.slotsFor(doctor, WEDNESDAY);

        assertThat(slots).hasSize(2);
        assertThat(slots).noneMatch(SlotDto::available);
        assertThat(slots).allMatch(slot -> slot.reason().equals("This doctor is not taking bookings right now"));
    }

    @Test
    @DisplayName("slots that already started stay listed and say so")
    void pastSlotsAreExplained() {
        Doctor doctor = doctor(30, true);
        LocalDate yesterday = WEDNESDAY.minusDays(1);
        when(scheduleRepository.findByDoctorIdAndDayOfWeek(DOCTOR_ID, yesterday.getDayOfWeek()))
                .thenReturn(List.of(block("09:00", "10:00")));
        when(leaveRepository.findByDoctorIdAndLeaveDateAndApprovedTrue(DOCTOR_ID, yesterday)).thenReturn(List.of());
        when(appointmentRepository.findByDoctorIdAndSlotStartBetweenAndStatusOrderBySlotStartAsc(
                DOCTOR_ID, yesterday.atStartOfDay(), yesterday.plusDays(1).atStartOfDay(),
                AppointmentStatus.SCHEDULED)).thenReturn(List.of());

        List<SlotDto> slots = slotService.slotsFor(doctor, yesterday);

        assertThat(slots).hasSize(2);
        assertThat(slots).allMatch(slot -> slot.reason().equals("That slot has already passed"));
    }

    @Test
    @DisplayName("booking inside the lunch gap is refused as working hours")
    void breakGapIsNotBookable() {
        Doctor doctor = doctor(30, true);
        givenDay(List.of(block("09:00", "13:00"), block("14:00", "17:00")), List.of(), List.of());

        assertThatThrownBy(() -> slotService.requireBookable(doctor, at("13:00")))
                .isInstanceOf(SlotUnavailableException.class)
                .hasMessage("The doctor does not work at this time");
    }

    @Test
    @DisplayName("a start that is not on the consultation grid is refused")
    void offGridStartIsRefused() {
        Doctor doctor = doctor(30, true);
        givenDay(List.of(block("09:00", "13:00")), List.of(), List.of());

        assertThatThrownBy(() -> slotService.requireBookable(doctor, at("09:20")))
                .isInstanceOf(SlotUnavailableException.class)
                .hasMessage("The time does not line up with the doctor's 30-minute schedule");
    }

    @Test
    @DisplayName("a consultation that would run past the block end is refused")
    void slotMustFitBeforeBlockEnd() {
        Doctor doctor = doctor(45, true);
        givenDay(List.of(block("09:00", "13:00")), List.of(), List.of());

        // The grid is anchored at 09:00, so 12:45 is a legal start but 12:45 + 45 min
        // overruns the 13:00 block end; 12:00 is the last start that fits.
        assertThatThrownBy(() -> slotService.requireBookable(doctor, at("12:45")))
                .isInstanceOf(SlotUnavailableException.class)
                .hasMessage("A 45-minute consultation does not fit before the session ends");
        assertThat(slotService.requireBookable(doctor, at("12:00")))
                .isEqualTo(LocalDateTime.of(WEDNESDAY, LocalTime.of(12, 45)));
    }

    @Test
    @DisplayName("an approved leave removes exactly the hours it covers")
    void approvedLeaveClosesThoseSlots() {
        Doctor doctor = doctor(30, true);
        givenDay(List.of(block("09:00", "11:00")),
                List.of(leave("10:00", "11:00")), List.of());

        List<SlotDto> slots = slotService.slotsFor(doctor, WEDNESDAY);

        assertThat(slots).hasSize(4);
        assertThat(slots).filteredOn(SlotDto::available).extracting(SlotDto::start)
                .containsExactly(LocalDateTime.of(WEDNESDAY, LocalTime.of(9, 0)),
                        LocalDateTime.of(WEDNESDAY, LocalTime.of(9, 30)));
        assertThat(slots).filteredOn(slot -> !slot.available()).allMatch(
                slot -> "The doctor is on approved leave at this time".equals(slot.reason()));
    }

    @Test
    @DisplayName("a live booking blocks its slot and the availability feed names the appointment")
    void liveBookingBlocksItsSlot() {
        Doctor doctor = doctor(30, true);
        givenDay(List.of(block("09:00", "10:00")), List.of(),
                List.of(booked(7L, at("09:30"), AppointmentStatus.SCHEDULED)));

        List<SlotDto> slots = slotService.slotsFor(doctor, WEDNESDAY);

        assertThat(slots.get(0).available()).isTrue();
        assertThat(slots.get(1).available()).isFalse();
        assertThat(slots.get(1).reason()).isEqualTo("This slot is already booked");
        assertThat(slots.get(1).appointmentId()).isEqualTo(7L);

        assertThatThrownBy(() -> slotService.requireBookable(doctor, at("09:30")))
                .isInstanceOf(SlotUnavailableException.class)
                .hasMessage("This slot is already booked");
    }

    @Test
    @DisplayName("requireBookable returns the slot end the appointment should store")
    void requireBookableReturnsSlotEnd() {
        Doctor doctor = doctor(45, true);
        givenDay(List.of(block("09:00", "13:00")), List.of(), List.of());

        assertThat(slotService.requireBookable(doctor, at("10:30")))
                .isEqualTo(LocalDateTime.of(WEDNESDAY, LocalTime.of(11, 15)));
    }

    private void givenDay(List<DoctorSchedule> blocks, List<DoctorLeave> leaves, List<Appointment> bookings) {
        when(scheduleRepository.findByDoctorIdAndDayOfWeek(DOCTOR_ID, WEDNESDAY.getDayOfWeek()))
                .thenReturn(blocks);
        when(leaveRepository.findByDoctorIdAndLeaveDateAndApprovedTrue(DOCTOR_ID, WEDNESDAY))
                .thenReturn(leaves);
        when(appointmentRepository.findByDoctorIdAndSlotStartBetweenAndStatusOrderBySlotStartAsc(
                DOCTOR_ID, WEDNESDAY.atStartOfDay(), WEDNESDAY.plusDays(1).atStartOfDay(),
                AppointmentStatus.SCHEDULED)).thenReturn(bookings);
    }

    private static LocalDateTime at(String time) {
        return LocalDateTime.of(WEDNESDAY, LocalTime.parse(time));
    }

    private static Doctor doctor(int consultationMinutes, boolean enabled) {
        Doctor doctor = new Doctor();
        doctor.setId(DOCTOR_ID);
        doctor.setName("Dr Test");
        doctor.setSpecialization("General Medicine");
        doctor.setRegistrationNumber("REG-1");
        doctor.setConsultationMinutes(consultationMinutes);
        doctor.setConsultationFee(new BigDecimal("500.00"));
        doctor.setEnabled(enabled);
        return doctor;
    }

    private static DoctorSchedule block(String start, String end) {
        DoctorSchedule schedule = new DoctorSchedule();
        schedule.setDayOfWeek(WEDNESDAY.getDayOfWeek());
        schedule.setStartTime(LocalTime.parse(start));
        schedule.setEndTime(LocalTime.parse(end));
        return schedule;
    }

    private static DoctorLeave leave(String start, String end) {
        return new DoctorLeave(null, WEDNESDAY, LocalTime.parse(start), LocalTime.parse(end),
                "Conference", LocalDateTime.of(WEDNESDAY, LocalTime.MIDNIGHT));
    }

    private static Appointment booked(Long id, LocalDateTime start, AppointmentStatus status) {
        Appointment appointment = new Appointment();
        appointment.setId(id);
        appointment.setSlotStart(start);
        appointment.setSlotEnd(start.plusMinutes(30));
        appointment.setStatus(status);
        return appointment;
    }
}
