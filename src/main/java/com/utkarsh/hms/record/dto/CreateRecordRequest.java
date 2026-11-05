package com.utkarsh.hms.record.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record CreateRecordRequest(
        Long appointmentId,

        @Size(max = 255, message = "vitals must be 255 characters or fewer")
        String vitals,

        @NotBlank(message = "diagnosis is required")
        @Size(max = 255, message = "diagnosis must be 255 characters or fewer")
        String diagnosis,

        @Size(max = 2000, message = "notes must be 2000 characters or fewer")
        String notes,

        @Size(max = 2000, message = "prescription must be 2000 characters or fewer")
        String prescription,

        LocalDate followUpDate) implements ClinicalNote {
}
