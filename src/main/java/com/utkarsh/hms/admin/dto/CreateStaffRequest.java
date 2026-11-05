package com.utkarsh.hms.admin.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record CreateStaffRequest(
        @NotBlank(message = "email is required")
        @Email(message = "email must be a valid address")
        String email,

        @NotBlank(message = "password is required")
        @Size(min = 10, max = 64, message = "password must be between 10 and 64 characters")
        String password,

        @NotBlank(message = "fullName is required")
        @Size(max = 120, message = "fullName must be 120 characters or fewer")
        String fullName) {
}
