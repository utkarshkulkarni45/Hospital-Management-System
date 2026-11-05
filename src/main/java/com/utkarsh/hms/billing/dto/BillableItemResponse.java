package com.utkarsh.hms.billing.dto;

import com.utkarsh.hms.billing.entity.BillableCategory;

import java.math.BigDecimal;

public record BillableItemResponse(
        String code,
        String name,
        BillableCategory category,
        BigDecimal unitPrice) {
}
