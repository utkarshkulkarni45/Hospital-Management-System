package com.utkarsh.hms.record.repository;

import com.utkarsh.hms.record.entity.MedicalRecord;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDateTime;
import java.util.Optional;

public interface MedicalRecordRepository extends JpaRepository<MedicalRecord, Long> {

    Optional<MedicalRecord> findByAppointmentId(Long appointmentId);

    Page<MedicalRecord> findByPatientIdOrderByCreatedAtDesc(Long patientId, Pageable pageable);

    Page<MedicalRecord> findByPatientIdAndCreatedAtGreaterThanEqualOrderByCreatedAtDesc(
            Long patientId, LocalDateTime since, Pageable pageable);

    Page<MedicalRecord> findByDoctorIdOrderByCreatedAtDesc(Long doctorId, Pageable pageable);
}
