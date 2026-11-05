package com.utkarsh.hms.record.dto;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

/**
 * {@code expectedVersion} is the version the doctor read, so an edit written on top
 * of a stale note is refused instead of silently replacing a newer one.
 */
public record UpdateRecordRequest(
        @NotNull(message = "expectedVersion is required, read the record first")
        Integer expectedVersion,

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
