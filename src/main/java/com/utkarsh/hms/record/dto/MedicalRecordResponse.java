package com.utkarsh.hms.record.dto;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record MedicalRecordResponse(
        Long id,
        Long appointmentId,
        Long patientId,
        String patientName,
        Long doctorId,
        String doctorName,
        String vitals,
        String diagnosis,
        String notes,
        String prescription,
        LocalDate followUpDate,
        Long recordedByUserId,
        LocalDateTime createdAt,
        LocalDateTime updatedAt,
        int version) {
}
