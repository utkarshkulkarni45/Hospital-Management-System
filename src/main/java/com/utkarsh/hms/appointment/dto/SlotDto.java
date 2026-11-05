package com.utkarsh.hms.appointment.dto;

import java.time.LocalDateTime;

/**
 * A slot the patient can act on. {@code reason} explains why an unavailable slot
 * is unavailable, which is more useful than silently hiding it.
 */
public record SlotDto(
        LocalDateTime start,
        LocalDateTime end,
        boolean available,
        String reason,
        Long appointmentId) {
}
