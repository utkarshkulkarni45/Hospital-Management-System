package com.utkarsh.hms.billing.controller;

import com.utkarsh.hms.billing.dto.AddInvoiceItemRequest;
import com.utkarsh.hms.billing.dto.BillableItemResponse;
import com.utkarsh.hms.billing.dto.InvoiceResponse;
import com.utkarsh.hms.billing.entity.InvoiceStatus;
import com.utkarsh.hms.billing.entity.PaymentMethod;
import com.utkarsh.hms.billing.service.BillingService;
import com.utkarsh.hms.common.PageResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import org.springframework.data.domain.Pageable;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

@RestController
@RequestMapping("/api")
public class BillingController {

    private final BillingService billingService;

    public BillingController(BillingService billingService) {
        this.billingService = billingService;
    }

    @GetMapping("/invoices")
    @PreAuthorize("hasAnyRole('RECEPTIONIST', 'ADMIN', 'PATIENT')")
    public PageResponse<InvoiceResponse> list(
            @RequestParam(required = false) InvoiceStatus status,
            @PageableDefault(size = 20) Pageable pageable) {
        return billingService.list(status, pageable);
    }

    @GetMapping("/invoices/{id}")
    public InvoiceResponse detail(@PathVariable Long id) {
        return billingService.detail(id);
    }

    @GetMapping("/invoices/by-appointment/{appointmentId}")
    public InvoiceResponse byAppointment(@PathVariable Long appointmentId) {
        return billingService.byAppointment(appointmentId);
    }

    @PostMapping("/invoices/{id}/items")
    @PreAuthorize("hasAnyRole('RECEPTIONIST', 'ADMIN')")
    public InvoiceResponse addItems(@PathVariable Long id,
                                   @Valid @NotEmpty(message = "at least one item is required")
                                   @RequestBody List<AddInvoiceItemRequest> items) {
        return billingService.addItems(id, items);
    }

    @PutMapping("/invoices/{id}/pay")
    @PreAuthorize("hasAnyRole('RECEPTIONIST', 'ADMIN')")
    public InvoiceResponse pay(@PathVariable Long id, @RequestParam PaymentMethod method) {
        return billingService.markPaid(id, method);
    }

    @PutMapping("/invoices/{id}/void")
    @PreAuthorize("hasRole('ADMIN')")
    public InvoiceResponse voidInvoice(@PathVariable Long id) {
        return billingService.voidInvoice(id);
    }

    @GetMapping("/billable-items")
    public List<BillableItemResponse> catalogue() {
        return billingService.catalogue();
    }
}
