package com.utkarsh.hms.patient.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/** The subset a patient may change without a receptionist: how to reach them. */
public record UpdateContactRequest(
        @NotBlank(message = "phone is required")
        @Pattern(regexp = "\\+?[0-9]{6,20}", message = "phone must be 6 to 20 digits, optionally with a leading +")
        String phone,

        @NotBlank(message = "email is required")
        @Email(message = "email must be a valid address")
        @Size(max = 190, message = "email must be 190 characters or fewer")
        String email,

        @Size(max = 255, message = "address must be 255 characters or fewer")
        String address) {
}
