package com.utkarsh.hms.patient.repository;

import com.utkarsh.hms.patient.entity.Patient;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Query;

import java.util.Optional;

public interface PatientRepository
        extends JpaRepository<Patient, Long>, JpaSpecificationExecutor<Patient> {

    Optional<Patient> findByUserId(Long userId);

    Optional<Patient> findByEmailIgnoreCase(String email);

    @Query("""
            select p from Patient p
            where lower(p.name) like lower(concat(:term, '%'))
               or p.phone like concat(:term, '%')
            order by p.name
            """)
    Page<Patient> findByNameOrPhoneStartingWith(String term, Pageable pageable);
}
