package com.utkarsh.hms.doctor.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;
import java.time.LocalTime;

public record LeaveRequest(
        @NotNull(message = "leaveDate is required")
        LocalDate leaveDate,

        @NotNull(message = "startTime is required")
        LocalTime startTime,

        @NotNull(message = "endTime is required")
        LocalTime endTime,

        @NotBlank(message = "reason is required")
        @Size(max = 160, message = "reason must be 160 characters or fewer")
        String reason) {
}
