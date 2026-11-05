package com.utkarsh.hms.auth.dto;

import com.utkarsh.hms.patient.dto.PatientRequest;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

/**
 * Self-registration creates the login account and the patient profile in one
 * transaction, so nobody can ever hold a token without a matching record.
 */
public record RegisterRequest(
        @NotBlank(message = "email is required")
        @Email(message = "email must be a valid address")
        String email,

        @NotBlank(message = "password is required")
        @Size(min = 10, max = 64, message = "password must be between 10 and 64 characters")
        String password,

        @NotNull(message = "profile is required")
        @Valid
        PatientRequest profile) {
}
