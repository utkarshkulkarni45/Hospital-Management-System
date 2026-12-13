package com.utkarsh.hms.billing.repository;

import com.utkarsh.hms.billing.entity.Invoice;
import com.utkarsh.hms.billing.entity.InvoiceStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface InvoiceRepository extends JpaRepository<Invoice, Long> {

    Optional<Invoice> findByAppointmentId(Long appointmentId);

    Optional<Invoice> findByInvoiceNumber(String invoiceNumber);

    /**
     * Every invoice row maps its patient and appointment ids, so both are fetched
     * with the page. The line items are a collection: a join fetch there would
     * paginate in memory, so {@code Invoice.items} is batch fetched instead.
     */
    @EntityGraph(attributePaths = {"patient", "appointment"})
    Page<Invoice> findByPatientIdOrderByCreatedAtDesc(Long patientId, Pageable pageable);

    @EntityGraph(attributePaths = {"patient", "appointment"})
    Page<Invoice> findByStatusOrderByCreatedAtDesc(InvoiceStatus status, Pageable pageable);

    @EntityGraph(attributePaths = {"patient", "appointment"})
    Page<Invoice> findByPatientIdAndStatusOrderByCreatedAtDesc(Long patientId, InvoiceStatus status,
                                                              Pageable pageable);

    @Override
    @EntityGraph(attributePaths = {"patient", "appointment"})
    Page<Invoice> findAll(Pageable pageable);

    long countByStatus(InvoiceStatus status);
}
