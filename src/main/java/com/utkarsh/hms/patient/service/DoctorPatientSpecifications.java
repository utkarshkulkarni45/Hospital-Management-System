package com.utkarsh.hms.patient.service;

import com.utkarsh.hms.appointment.entity.Appointment;
import com.utkarsh.hms.patient.entity.Patient;
import jakarta.persistence.criteria.Subquery;
import org.springframework.data.jpa.domain.Specification;

/**
 * "A doctor sees only their own patients" resolved in the database rather than in
 * a loop: the patient list is a subquery over the appointments table, so it stays
 * paginated no matter how many patients a doctor has.
 */
public final class DoctorPatientSpecifications {

    private DoctorPatientSpecifications() {
    }

    public static Specification<Patient> treatedByDoctor(Long doctorId) {
        return (root, query, builder) -> {
            Subquery<Long> appointmentsOfDoctor = query.subquery(Long.class);
            var appointment = appointmentsOfDoctor.from(Appointment.class);
            appointmentsOfDoctor
                    .select(appointment.get("patient").get("id").as(Long.class))
                    .where(builder.equal(appointment.get("doctor").get("id"), doctorId));
            return root.get("id").in(appointmentsOfDoctor);
        };
    }
}
