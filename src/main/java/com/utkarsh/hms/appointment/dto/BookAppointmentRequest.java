package com.utkarsh.hms.appointment.dto;

import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDateTime;

/**
 * {@code patientId} is honoured only for staff callers. A patient booking for
 * somebody else is rejected, because the identity always comes from the token.
 */
public record BookAppointmentRequest(
        @NotNull(message = "doctorId is required")
        Long doctorId,

        Long patientId,

        @NotNull(message = "slotStart is required")
        LocalDateTime slotStart,

        @Size(max = 255, message = "reason must be 255 characters or fewer")
        String reason) {
}
