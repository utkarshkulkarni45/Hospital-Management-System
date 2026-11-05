package com.utkarsh.hms.billing.dto;

import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;

/** The caller names a catalogue code and a quantity; the price is always read from the server. */
public record AddInvoiceItemRequest(
        @NotBlank(message = "code is required")
        String code,

        @Min(value = 1, message = "quantity must be at least 1")
        int quantity) {
}
