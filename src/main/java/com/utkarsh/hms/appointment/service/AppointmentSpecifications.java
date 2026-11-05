package com.utkarsh.hms.appointment.service;

import com.utkarsh.hms.appointment.entity.Appointment;
import com.utkarsh.hms.appointment.entity.AppointmentStatus;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;

/** Optional filters for the reception day view and for patient history. */
public final class AppointmentSpecifications {

    private AppointmentSpecifications() {
    }

    public static Specification<Appointment> filtered(Long patientId, Long doctorId, AppointmentStatus status,
                                                      LocalDateTime from, LocalDateTime to) {
        return (root, query, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (patientId != null) {
                predicates.add(builder.equal(root.get("patient").get("id"), patientId));
            }
            if (doctorId != null) {
                predicates.add(builder.equal(root.get("doctor").get("id"), doctorId));
            }
            if (status != null) {
                predicates.add(builder.equal(root.get("status"), status));
            }
            if (from != null) {
                predicates.add(builder.greaterThanOrEqualTo(root.get("slotStart"), from));
            }
            if (to != null) {
                predicates.add(builder.lessThan(root.get("slotStart"), to));
            }
            if (query != null) {
                query.orderBy(builder.asc(root.get("slotStart")));
            }
            return builder.and(predicates.toArray(Predicate[]::new));
        };
    }
}
