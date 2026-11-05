package com.utkarsh.hms.billing.repository;

import com.utkarsh.hms.billing.entity.Invoice;
import com.utkarsh.hms.billing.entity.InvoiceStatus;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.Optional;

public interface InvoiceRepository extends JpaRepository<Invoice, Long> {

    Optional<Invoice> findByAppointmentId(Long appointmentId);

    Optional<Invoice> findByInvoiceNumber(String invoiceNumber);

    Page<Invoice> findByPatientIdOrderByCreatedAtDesc(Long patientId, Pageable pageable);

    Page<Invoice> findByStatusOrderByCreatedAtDesc(InvoiceStatus status, Pageable pageable);

    Page<Invoice> findByPatientIdAndStatusOrderByCreatedAtDesc(Long patientId, InvoiceStatus status,
                                                              Pageable pageable);

    long countByStatus(InvoiceStatus status);
}
