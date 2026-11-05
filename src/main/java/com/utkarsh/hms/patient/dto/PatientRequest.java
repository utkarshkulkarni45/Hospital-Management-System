package com.utkarsh.hms.patient.dto;

import com.utkarsh.hms.patient.entity.Gender;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Past;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.time.LocalDate;

public record PatientRequest(
        @NotBlank(message = "name is required")
        @Size(max = 120, message = "name must be 120 characters or fewer")
        String name,

        @NotNull(message = "dateOfBirth is required")
        @Past(message = "dateOfBirth must be in the past")
        LocalDate dateOfBirth,

        @NotNull(message = "gender is required")
        Gender gender,

        @NotBlank(message = "phone is required")
        @Pattern(regexp = "\\+?[0-9]{6,20}", message = "phone must be 6 to 20 digits, optionally with a leading +")
        String phone,

        @NotBlank(message = "email is required")
        @Email(message = "email must be a valid address")
        @Size(max = 190, message = "email must be 190 characters or fewer")
        String email,

        @Size(max = 5, message = "bloodGroup must be 5 characters or fewer")
        String bloodGroup,

        @Size(max = 255, message = "address must be 255 characters or fewer")
        String address,

        @Size(max = 255, message = "allergies must be 255 characters or fewer")
        String allergies) {
}
