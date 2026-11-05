package com.utkarsh.hms.billing.dto;

import com.utkarsh.hms.billing.entity.InvoiceStatus;
import com.utkarsh.hms.billing.entity.PaymentMethod;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;

public record InvoiceResponse(
        Long id,
        String invoiceNumber,
        Long appointmentId,
        Long patientId,
        String patientName,
        InvoiceStatus status,
        BigDecimal totalAmount,
        LocalDateTime paidAt,
        PaymentMethod paymentMethod,
        LocalDateTime createdAt,
        List<Item> items) {

    public record Item(String billableItemCode, String description, int quantity,
                       BigDecimal unitPrice, BigDecimal lineAmount) {
    }
}
