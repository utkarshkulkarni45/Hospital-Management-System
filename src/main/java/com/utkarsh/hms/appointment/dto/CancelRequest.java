package com.utkarsh.hms.appointment.dto;

import jakarta.validation.constraints.Size;

public record CancelRequest(
        @Size(max = 255, message = "reason must be 255 characters or fewer")
        String reason) {
}
