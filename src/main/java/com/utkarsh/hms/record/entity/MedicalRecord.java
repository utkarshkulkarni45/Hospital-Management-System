package com.utkarsh.hms.record.entity;

import com.utkarsh.hms.common.Auditable;
import com.utkarsh.hms.appointment.entity.Appointment;
import com.utkarsh.hms.doctor.entity.Doctor;
import com.utkarsh.hms.patient.entity.Patient;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDate;

@Entity
@Table(name = "medical_records")
@Getter
@Setter
@NoArgsConstructor
public class MedicalRecord extends Auditable {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    /** One record per visit: a second note on the same appointment is an edit, not a new row. */
    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "appointment_id", unique = true)
    private Appointment appointment;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "patient_id")
    private Patient patient;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "doctor_id")
    private Doctor doctor;

    /**
     * Stored as text rather than one column per vital. Vitals differ by
     * department, and inventing a column for each would make the table a
     * pharmacy and lab form at once.
     */
    @Column(length = 255)
    private String vitals;

    @Column(nullable = false, length = 255)
    private String diagnosis;

    @Column(length = 2000)
    private String notes;

    @Column(length = 2000)
    private String prescription;

    @Column(name = "follow_up_date")
    private LocalDate followUpDate;

    @Column(name = "recorded_by", nullable = false)
    private Long recordedByUserId;

    @Version
    @Column(nullable = false)
    private int version;
}
