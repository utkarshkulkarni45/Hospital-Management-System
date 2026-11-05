package com.utkarsh.hms.doctor.service;

import com.utkarsh.hms.doctor.entity.Doctor;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.util.ArrayList;
import java.util.List;

public final class DoctorSpecifications {

    private DoctorSpecifications() {
    }

    public static Specification<Doctor> matching(String term, String specialization, boolean onlyEnabled) {
        return (root, query, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (onlyEnabled) {
                predicates.add(builder.isTrue(root.get("enabled")));
            }
            if (term != null && !term.isBlank()) {
                String contains = "%" + term.trim().toLowerCase() + "%";
                predicates.add(builder.or(
                        builder.like(builder.lower(root.get("name")), contains),
                        builder.like(builder.lower(root.get("specialization")), contains)));
            }
            if (specialization != null && !specialization.isBlank()) {
                predicates.add(builder.equal(builder.lower(root.get("specialization")),
                        specialization.trim().toLowerCase()));
            }
            return builder.and(predicates.toArray(Predicate[]::new));
        };
    }
}
