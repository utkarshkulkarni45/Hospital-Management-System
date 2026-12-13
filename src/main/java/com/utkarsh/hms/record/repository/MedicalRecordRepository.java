package com.utkarsh.hms.record.repository;

import com.utkarsh.hms.record.entity.MedicalRecord;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.Optional;

public interface MedicalRecordRepository extends JpaRepository<MedicalRecord, Long> {

    Optional<MedicalRecord> findByAppointmentId(Long appointmentId);

    /** A history page maps appointment, patient and doctor, so all three come back with it. */
    @EntityGraph(attributePaths = {"appointment", "patient", "doctor"})
    Page<MedicalRecord> findByPatientIdOrderByCreatedAtDesc(Long patientId, Pageable pageable);

    @EntityGraph(attributePaths = {"appointment", "patient", "doctor"})
    Page<MedicalRecord> findByPatientIdAndCreatedAtGreaterThanEqualOrderByCreatedAtDesc(
            Long patientId, LocalDateTime since, Pageable pageable);

    @EntityGraph(attributePaths = {"appointment", "patient", "doctor"})
    Page<MedicalRecord> findByDoctorIdOrderByCreatedAtDesc(Long doctorId, Pageable pageable);
}
