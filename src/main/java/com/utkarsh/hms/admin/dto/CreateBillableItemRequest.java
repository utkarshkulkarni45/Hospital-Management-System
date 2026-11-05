package com.utkarsh.hms.admin.dto;

import com.utkarsh.hms.billing.entity.BillableCategory;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

import java.math.BigDecimal;

public record CreateBillableItemRequest(
        @NotBlank(message = "code is required")
        @Size(max = 30, message = "code must be 30 characters or fewer")
        String code,

        @NotBlank(message = "name is required")
        @Size(max = 120, message = "name must be 120 characters or fewer")
        String name,

        @NotNull(message = "category is required")
        BillableCategory category,

        @NotNull(message = "unitPrice is required")
        @Positive(message = "unitPrice must be greater than zero")
        BigDecimal unitPrice) {
}
