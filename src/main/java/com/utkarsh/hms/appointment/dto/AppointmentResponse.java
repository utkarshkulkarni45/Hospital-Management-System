package com.utkarsh.hms.appointment.dto;

import com.utkarsh.hms.appointment.entity.AppointmentStatus;

import java.time.LocalDateTime;

public record AppointmentResponse(
        Long id,
        Long doctorId,
        String doctorName,
        String specialization,
        Long patientId,
        String patientName,
        LocalDateTime slotStart,
        LocalDateTime slotEnd,
        AppointmentStatus status,
        String reason,
        LocalDateTime createdAt,
        boolean cancellable) {
}
