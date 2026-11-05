package com.utkarsh.hms.doctor.dto;

import java.time.LocalDate;
import java.time.LocalTime;

public record LeaveResponse(
        Long id,
        LocalDate leaveDate,
        LocalTime startTime,
        LocalTime endTime,
        String reason,
        boolean approved) {
}
