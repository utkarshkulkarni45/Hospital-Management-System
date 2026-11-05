package com.utkarsh.hms.billing.service;

import com.utkarsh.hms.appointment.entity.Appointment;
import com.utkarsh.hms.billing.dto.AddInvoiceItemRequest;
import com.utkarsh.hms.billing.dto.BillableItemResponse;
import com.utkarsh.hms.billing.dto.InvoiceResponse;
import com.utkarsh.hms.billing.entity.BillableItem;
import com.utkarsh.hms.billing.entity.Invoice;
import com.utkarsh.hms.billing.entity.InvoiceItem;
import com.utkarsh.hms.billing.entity.InvoiceStatus;
import com.utkarsh.hms.billing.entity.PaymentMethod;
import com.utkarsh.hms.billing.repository.BillableItemRepository;
import com.utkarsh.hms.billing.repository.InvoiceRepository;
import com.utkarsh.hms.auth.security.AccessControl;
import com.utkarsh.hms.common.PageResponse;
import com.utkarsh.hms.common.Role;
import com.utkarsh.hms.common.exception.ApiRequestException;
import org.springframework.data.domain.Pageable;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.List;

/**
 * Turns a finished visit into money. Prices are never taken from the request: a
 * line is always priced from the catalogue (or the doctor profile for the
 * consultation) at the moment the invoice is written.
 */
@Service
public class BillingService {

    private final InvoiceRepository invoiceRepository;
    private final BillableItemRepository billableItemRepository;
    private final AccessControl accessControl;
    private final Clock clock;

    public BillingService(InvoiceRepository invoiceRepository,
                          BillableItemRepository billableItemRepository,
                          AccessControl accessControl,
                          Clock clock) {
        this.invoiceRepository = invoiceRepository;
        this.billableItemRepository = billableItemRepository;
        this.accessControl = accessControl;
        this.clock = clock;
    }

    /** Called when a visit is closed. Re-running it for the same appointment changes nothing. */
    @Transactional
    public Invoice createForVisit(Appointment appointment) {
        return invoiceRepository.findByAppointmentId(appointment.getId()).orElseGet(() -> {
            Invoice invoice = new Invoice();
            invoice.setAppointment(appointment);
            invoice.setPatient(appointment.getPatient());
            invoice.setStatus(InvoiceStatus.UNPAID);
            invoiceRepository.saveAndFlush(invoice);
            invoice.setInvoiceNumber(formatNumber(invoice.getId(), invoice.getCreatedAt()));
            invoice.addItem(consultationLine(appointment));
            return invoiceRepository.save(invoice);
        });
    }

    @Transactional
    public InvoiceResponse addItems(Long invoiceId, List<AddInvoiceItemRequest> requests) {
        Invoice invoice = findInvoice(invoiceId);
        requireStaff();
        if (invoice.getStatus() != InvoiceStatus.UNPAID) {
            throw ApiRequestException.conflict("Only an unpaid invoice can be edited");
        }
        for (AddInvoiceItemRequest request : requests) {
            BillableItem item = billableItemRepository.findByCode(request.code())
                    .filter(BillableItem::isActive)
                    .orElseThrow(() -> ApiRequestException.notFound("No billable item with code " + request.code()));
            invoice.addItem(new InvoiceItem(item.getCode(), item.getName(), request.quantity(), item.getUnitPrice()));
        }
        return toResponse(invoiceRepository.save(invoice));
    }

    @Transactional
    public InvoiceResponse markPaid(Long invoiceId, PaymentMethod method) {
        Invoice invoice = findInvoice(invoiceId);
        requireStaff();
        if (invoice.getStatus() == InvoiceStatus.PAID) {
            throw ApiRequestException.conflict("This invoice is already paid");
        }
        if (invoice.getStatus() == InvoiceStatus.VOID) {
            throw ApiRequestException.conflict("A voided invoice cannot be paid");
        }
        if (invoice.getTotalAmount().compareTo(BigDecimal.ZERO) <= 0) {
            throw ApiRequestException.badRequest("An invoice with no chargeable lines cannot be paid");
        }
        invoice.setStatus(InvoiceStatus.PAID);
        invoice.setPaymentMethod(method);
        invoice.setPaidAt(LocalDateTime.now(clock));
        return toResponse(invoiceRepository.save(invoice));
    }

    @Transactional
    public InvoiceResponse voidInvoice(Long invoiceId) {
        Invoice invoice = findInvoice(invoiceId);
        if (invoice.getStatus() == InvoiceStatus.PAID) {
            throw ApiRequestException.conflict("A paid invoice cannot be voided, record a refund instead");
        }
        invoice.setStatus(InvoiceStatus.VOID);
        return toResponse(invoiceRepository.save(invoice));
    }

    @Transactional(readOnly = true)
    public InvoiceResponse byAppointment(Long appointmentId) {
        Invoice invoice = invoiceRepository.findByAppointmentId(appointmentId)
                .orElseThrow(() -> ApiRequestException.notFound(
                        "No invoice for appointment " + appointmentId));
        return readable(invoice);
    }

    @Transactional(readOnly = true)
    public InvoiceResponse detail(Long invoiceId) {
        return readable(findInvoice(invoiceId));
    }

    @Transactional(readOnly = true)
    public PageResponse<InvoiceResponse> list(InvoiceStatus status, Pageable pageable) {
        Role role = accessControl.currentPrincipal().role();
        if (role == Role.PATIENT) {
            // A patient only ever sees their own bills, whatever they ask for.
            Long ownPatientId = accessControl.currentPatient().getId();
            return PageResponse.of(status == null
                    ? invoiceRepository.findByPatientIdOrderByCreatedAtDesc(ownPatientId, pageable)
                    : invoiceRepository.findByPatientIdAndStatusOrderByCreatedAtDesc(ownPatientId, status, pageable),
                    this::toResponse);
        }
        if (role == Role.DOCTOR) {
            throw ApiRequestException.forbidden("Billing is handled by the reception desk");
        }
        return status == null
                ? PageResponse.of(invoiceRepository.findAll(pageable), this::toResponse)
                : PageResponse.of(invoiceRepository.findByStatusOrderByCreatedAtDesc(status, pageable), this::toResponse);
    }

    @Transactional(readOnly = true)
    public List<BillableItemResponse> catalogue() {
        return billableItemRepository.findByActiveTrueOrderByCodeAsc().stream()
                .map(item -> new BillableItemResponse(item.getCode(), item.getName(), item.getCategory(),
                        item.getUnitPrice()))
                .toList();
    }

    private Invoice findInvoice(Long invoiceId) {
        return invoiceRepository.findById(invoiceId)
                .orElseThrow(() -> ApiRequestException.notFound("Invoice " + invoiceId + " not found"));
    }

    private InvoiceResponse readable(Invoice invoice) {
        if (!accessControl.canReadPatient(invoice.getPatient().getId())) {
            throw ApiRequestException.forbidden("This invoice belongs to another patient");
        }
        return toResponse(invoice);
    }

    private void requireStaff() {
        Role role = accessControl.currentPrincipal().role();
        if (role != Role.RECEPTIONIST && role != Role.ADMIN) {
            throw ApiRequestException.forbidden("Only the reception desk can change a bill");
        }
    }

    private InvoiceItem consultationLine(Appointment appointment) {
        String label = "Consultation - " + appointment.getDoctor().getName()
                + " (" + appointment.getDoctor().getConsultationMinutes() + " min)";
        return new InvoiceItem(null, label, 1, appointment.getDoctor().getConsultationFee());
    }

    private static String formatNumber(Long id, LocalDateTime issuedAt) {
        return "INV-%d-%06d".formatted(issuedAt.getYear(), id);
    }

    private InvoiceResponse toResponse(Invoice invoice) {
        return new InvoiceResponse(
                invoice.getId(),
                invoice.getInvoiceNumber(),
                invoice.getAppointment().getId(),
                invoice.getPatient().getId(),
                invoice.getPatient().getName(),
                invoice.getStatus(),
                invoice.getTotalAmount(),
                invoice.getPaidAt(),
                invoice.getPaymentMethod(),
                invoice.getCreatedAt(),
                invoice.getItems().stream()
                        .map(item -> new InvoiceResponse.Item(item.getBillableItemCode(), item.getDescription(),
                                item.getQuantity(), item.getUnitPrice(), item.getLineAmount()))
                        .toList());
    }
}
