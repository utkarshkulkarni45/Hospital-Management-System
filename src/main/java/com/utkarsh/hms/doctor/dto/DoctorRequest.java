package com.utkarsh.hms.doctor.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record DoctorRequest(
        @NotBlank(message = "name is required")
        @Size(max = 120, message = "name must be 120 characters or fewer")
        String name,

        @NotBlank(message = "specialization is required")
        @Size(max = 100, message = "specialization must be 100 characters or fewer")
        String specialization,

        @NotBlank(message = "registrationNumber is required")
        @Size(max = 40, message = "registrationNumber must be 40 characters or fewer")
        String registrationNumber,

        @NotNull(message = "consultationMinutes is required")
        @Min(value = 5, message = "consultationMinutes must be at least 5")
        Integer consultationMinutes,

        @NotNull(message = "consultationFee is required")
        @Positive(message = "consultationFee must be greater than zero")
        BigDecimal consultationFee,

        @Size(max = 20, message = "roomNumber must be 20 characters or fewer")
        String roomNumber,

        /** Optional: attach an existing login user id when creating the profile. */
        Long userId) {
}
