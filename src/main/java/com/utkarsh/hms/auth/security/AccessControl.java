package com.utkarsh.hms.auth.security;

import com.utkarsh.hms.appointment.repository.AppointmentRepository;
import com.utkarsh.hms.common.Role;
import com.utkarsh.hms.common.exception.ApiRequestException;
import com.utkarsh.hms.doctor.entity.Doctor;
import com.utkarsh.hms.doctor.repository.DoctorRepository;
import com.utkarsh.hms.patient.entity.Patient;
import com.utkarsh.hms.patient.repository.PatientRepository;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * Row-level ownership rules, kept out of the controllers so the same checks are
 * reused by {@code @PostAuthorize} expressions and by service code.
 *
 * <p>Global roles already decide <em>which endpoints</em> a caller may hit; this
 * class decides whether the specific row in the response belongs to them.
 */
@Component("accessControl")
public class AccessControl {

    private final PatientRepository patientRepository;
    private final DoctorRepository doctorRepository;
    private final AppointmentRepository appointmentRepository;

    public AccessControl(PatientRepository patientRepository,
                         DoctorRepository doctorRepository,
                         AppointmentRepository appointmentRepository) {
        this.patientRepository = patientRepository;
        this.doctorRepository = doctorRepository;
        this.appointmentRepository = appointmentRepository;
    }

    public AuthPrincipal currentPrincipal() {
        Object principal = SecurityContextHolder.getContext().getAuthentication() == null
                ? null
                : SecurityContextHolder.getContext().getAuthentication().getPrincipal();
        if (principal instanceof AuthPrincipal authPrincipal) {
            return authPrincipal;
        }
        throw ApiRequestException.forbidden("Not authenticated");
    }

    public Patient currentPatient() {
        return patientRepository.findByUserId(currentPrincipal().userId())
                .orElseThrow(() -> ApiRequestException.forbidden("No patient profile is linked to this account"));
    }

    public Doctor currentDoctor() {
        return doctorRepository.findByUserId(currentPrincipal().userId())
                .orElseThrow(() -> ApiRequestException.forbidden("No doctor profile is linked to this account"));
    }

    /**
     * Staff see every patient; a patient sees only themselves; a doctor sees a
     * patient only once an appointment exists between them.
     */
    public boolean canReadPatient(Long patientId) {
        AuthPrincipal principal = currentPrincipal();
        if (principal.role() == Role.ADMIN || principal.role() == Role.RECEPTIONIST) {
            return true;
        }
        if (principal.role() == Role.PATIENT) {
            return patientRepository.findByUserId(principal.userId())
                    .map(patient -> patient.getId().equals(patientId))
                    .orElse(false);
        }
        return doctorRepository.findByUserId(principal.userId())
                .map(doctor -> appointmentRepository.existsByDoctorIdAndPatientId(doctor.getId(), patientId))
                .orElse(false);
    }

    public boolean isSelfPatient(Long patientId) {
        AuthPrincipal principal = currentPrincipal();
        return principal.role() == Role.PATIENT
                && patientRepository.findByUserId(principal.userId())
                .map(patient -> patient.getId().equals(patientId))
                .orElse(false);
    }

    public boolean isSelfDoctor(Long doctorId) {
        AuthPrincipal principal = currentPrincipal();
        return principal.role() == Role.DOCTOR
                && doctorRepository.findByUserId(principal.userId())
                .map(doctor -> doctor.getId().equals(doctorId))
                .orElse(false);
    }
}
