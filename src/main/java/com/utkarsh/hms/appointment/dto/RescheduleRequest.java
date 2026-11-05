package com.utkarsh.hms.appointment.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

public record RescheduleRequest(
        @NotNull(message = "slotStart is required")
        LocalDateTime slotStart,

        @Size(max = 255, message = "reason must be 255 characters or fewer")
        String reason) {
}
