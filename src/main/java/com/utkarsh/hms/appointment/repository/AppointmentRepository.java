package com.utkarsh.hms.appointment.repository;

import com.utkarsh.hms.appointment.entity.Appointment;
import com.utkarsh.hms.appointment.entity.AppointmentStatus;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.data.jpa.repository.EntityGraph;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.JpaSpecificationExecutor;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

public interface AppointmentRepository
        extends JpaRepository<Appointment, Long>, JpaSpecificationExecutor<Appointment> {

    /**
     * First layer of double-booking prevention: {@code SELECT ... FOR UPDATE} on
     * the live row for this exact doctor and slot start. When no row matches,
     * InnoDB takes a gap lock over the unique index instead, so a second
     * concurrent insert either blocks or becomes the deadlock victim.
     */
    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("""
            select a from Appointment a
            where a.doctor.id = :doctorId
              and a.slotStart = :slotStart
              and a.status = com.utkarsh.hms.appointment.entity.AppointmentStatus.SCHEDULED
            """)
    Optional<Appointment> findLiveBookingWithLock(@Param("doctorId") Long doctorId,
                                                  @Param("slotStart") LocalDateTime slotStart);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    @Query("select a from Appointment a where a.id = :id")
    Optional<Appointment> findByIdWithLock(@Param("id") Long id);

    /**
     * The day sheet and the paged feed both map doctor and patient names, so both
     * are fetched with the rows instead of one select per distinct doctor and
     * patient. {@code open-in-view: false} would otherwise turn that into a lazy
     * load on the mapping path.
     */
    @EntityGraph(attributePaths = {"doctor", "patient"})
    List<Appointment> findByDoctorIdAndSlotStartBetweenAndStatusOrderBySlotStartAsc(
            Long doctorId, LocalDateTime from, LocalDateTime to, AppointmentStatus status);

    /** Same fetch graph for the filtered, sorted page behind {@code GET /api/appointments}. */
    @Override
    @EntityGraph(attributePaths = {"doctor", "patient"})
    Page<Appointment> findAll(Specification<Appointment> spec, Pageable pageable);

    Optional<Appointment> findByDoctorIdAndSlotStartAndStatus(
            Long doctorId, LocalDateTime slotStart, AppointmentStatus status);

    boolean existsByPatientIdAndSlotStartAndStatus(
            Long patientId, LocalDateTime slotStart, AppointmentStatus status);

    /** Backs the rule that a doctor may only open records of patients they have seen. */
    boolean existsByDoctorIdAndPatientId(Long doctorId, Long patientId);

    boolean existsByPatientIdAndDoctorIdAndSlotStartBetweenAndStatus(
            Long patientId, Long doctorId, LocalDateTime from, LocalDateTime to, AppointmentStatus status);

    Page<Appointment> findByPatientIdOrderBySlotStartDesc(Long patientId, Pageable pageable);

    Page<Appointment> findByDoctorIdOrderBySlotStartDesc(Long doctorId, Pageable pageable);

    List<Appointment> findByPatientIdAndStatusOrderBySlotStartAsc(Long patientId, AppointmentStatus status);

    /** Used to stop one patient holding two doctors at the same minute. */
    List<Appointment> findByPatientIdAndSlotStartBetweenAndStatus(Long patientId, LocalDateTime from,
                                                                 LocalDateTime to, AppointmentStatus status);
}
