package com.utkarsh.hms.appointment.entity;

import com.utkarsh.hms.common.Auditable;
import com.utkarsh.hms.doctor.entity.Doctor;
import com.utkarsh.hms.patient.entity.Patient;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.Table;
import jakarta.persistence.UniqueConstraint;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

@Entity
@Table(
        name = "appointments",
        uniqueConstraints = @UniqueConstraint(
                name = "uk_appointment_slot_live",
                columnNames = {"doctor_id", "slot_start", "active_status"})
)
@Getter
@Setter
@NoArgsConstructor
public class Appointment extends Auditable {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "doctor_id")
    private Doctor doctor;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "patient_id")
    private Patient patient;

    @Column(name = "slot_start", nullable = false)
    private java.time.LocalDateTime slotStart;

    @Column(name = "slot_end", nullable = false)
    private java.time.LocalDateTime slotEnd;

    @Enumerated(EnumType.STRING)
    @Column(nullable = false, length = 20)
    private AppointmentStatus status;

    /**
     * Mirror of {@code status} that is null for every terminal state, so the
     * unique constraint above only compares live rows. That is what lets a
     * cancelled slot be re-booked while the history stays in the table.
     */
    @Setter(AccessLevel.NONE)
    @Column(name = "active_status", length = 20)
    private String activeStatus;

    @Version
    @Column(nullable = false)
    private int version;

    @Column(length = 255)
    private String reason;

    @Column(name = "created_by")
    private Long createdByUserId;

    @Column(name = "cancelled_by")
    private Long cancelledByUserId;

    @Column(name = "cancel_reason", length = 255)
    private String cancelReason;

    public void setStatus(AppointmentStatus status) {
        this.status = status;
        this.activeStatus = status == AppointmentStatus.SCHEDULED ? status.name() : null;
    }

    public boolean isLive() {
        return status == AppointmentStatus.SCHEDULED;
    }
}
