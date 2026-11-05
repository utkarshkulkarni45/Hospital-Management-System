package com.utkarsh.hms.patient.service;

import com.utkarsh.hms.patient.entity.Gender;
import com.utkarsh.hms.patient.entity.Patient;
import jakarta.persistence.criteria.Predicate;
import org.springframework.data.jpa.domain.Specification;

import java.util.ArrayList;
import java.util.List;

/** Free-text search plus the filters the reception desk actually uses. */
public final class PatientSpecifications {

    private PatientSpecifications() {
    }

    public static Specification<Patient> matching(String term, Gender gender, String bloodGroup) {
        return (root, query, builder) -> {
            List<Predicate> predicates = new ArrayList<>();
            if (term != null && !term.isBlank()) {
                String trimmed = term.trim();
                String contains = "%" + trimmed.toLowerCase() + "%";
                List<Predicate> textMatches = List.of(
                        builder.like(builder.lower(root.get("name")), contains),
                        builder.like(root.get("phone"), trimmed + "%"),
                        builder.like(builder.lower(root.get("email")), contains));
                Long asId = asLongOrNull(trimmed);
                if (asId != null) {
                    // Letting a bare number match the patient id is how staff paste a
                    // MRN into the same box they type names into.
                    textMatches = new ArrayList<>(textMatches);
                    textMatches.add(builder.equal(root.get("id"), asId));
                }
                predicates.add(builder.or(textMatches.toArray(Predicate[]::new)));
            }
            if (gender != null) {
                predicates.add(builder.equal(root.get("gender"), gender));
            }
            if (bloodGroup != null && !bloodGroup.isBlank()) {
                predicates.add(builder.equal(builder.upper(root.get("bloodGroup")), bloodGroup.toUpperCase()));
            }
            return builder.and(predicates.toArray(Predicate[]::new));
        };
    }

    private static Long asLongOrNull(String value) {
        try {
            return Long.valueOf(value);
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
