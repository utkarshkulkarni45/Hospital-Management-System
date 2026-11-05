package com.utkarsh.hms.appointment.service;

import com.utkarsh.hms.appointment.dto.SlotDto;
import com.utkarsh.hms.common.exception.ApiRequestException;
import com.utkarsh.hms.doctor.entity.Doctor;
import com.utkarsh.hms.doctor.repository.DoctorRepository;
import org.springframework.stereotype.Service;

import java.time.Clock;
import java.time.LocalDate;
import java.util.List;

/**
 * Public-facing availability. A caller browsing for a doctor is allowed to see
 * which slots exist, but the response never carries another patient's identity.
 */
@Service
public class AvailabilityService {

    private static final int MAX_LOOKAHEAD_DAYS = 90;

    private final DoctorRepository doctorRepository;
    private final SlotService slotService;
    private final Clock clock;

    public AvailabilityService(DoctorRepository doctorRepository, SlotService slotService, Clock clock) {
        this.doctorRepository = doctorRepository;
        this.slotService = slotService;
        this.clock = clock;
    }

    public List<SlotDto> slotsOn(long doctorId, LocalDate date) {
        Doctor doctor = doctorRepository.findById(doctorId)
                .orElseThrow(() -> ApiRequestException.notFound("Doctor " + doctorId + " not found"));
        LocalDate today = LocalDate.now(clock);
        if (date.isBefore(today.minusDays(1)) || date.isAfter(today.plusDays(MAX_LOOKAHEAD_DAYS))) {
            throw ApiRequestException.badRequest(
                    "Availability is listed from yesterday up to " + MAX_LOOKAHEAD_DAYS + " days ahead");
        }
        return slotService.slotsFor(doctor, date);
    }
}
