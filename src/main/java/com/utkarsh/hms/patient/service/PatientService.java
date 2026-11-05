package com.utkarsh.hms.patient.service;

import com.utkarsh.hms.audit.AuditService;
import com.utkarsh.hms.auth.entity.User;
import com.utkarsh.hms.auth.security.AccessControl;
import com.utkarsh.hms.auth.security.AuthPrincipal;
import com.utkarsh.hms.common.PageResponse;
import com.utkarsh.hms.common.Role;
import com.utkarsh.hms.common.exception.ApiRequestException;
import com.utkarsh.hms.patient.dto.PatientRequest;
import com.utkarsh.hms.patient.dto.PatientResponse;
import com.utkarsh.hms.patient.dto.UpdateContactRequest;
import com.utkarsh.hms.patient.entity.Gender;
import com.utkarsh.hms.patient.entity.Patient;
import com.utkarsh.hms.patient.repository.PatientRepository;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.domain.Specification;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.Period;

@Service
public class PatientService {

    private final PatientRepository patientRepository;
    private final AccessControl accessControl;
    private final AuditService auditService;
    private final Clock clock;

    public PatientService(PatientRepository patientRepository,
                          AccessControl accessControl,
                          AuditService auditService,
                          Clock clock) {
        this.patientRepository = patientRepository;
        this.accessControl = accessControl;
        this.auditService = auditService;
        this.clock = clock;
    }

    @Transactional
    public PatientResponse create(PatientRequest request) {
        requireStaff();
        if (patientRepository.findByEmailIgnoreCase(request.email()).isPresent()) {
            throw ApiRequestException.conflict("A patient with that email already exists");
        }
        Patient patient = new Patient();
        copy(request, patient);
        patient.setCreatedAt(LocalDateTime.now(clock));
        return toResponse(patientRepository.save(patient));
    }

    /** Used by self-registration, where the login account is created first. */
    @Transactional
    public Patient registerFor(User user, PatientRequest request) {
        if (patientRepository.findByEmailIgnoreCase(request.email()).isPresent()
                || patientRepository.findByUserId(user.getId()).isPresent()) {
            throw ApiRequestException.conflict("That patient is already registered");
        }
        Patient patient = new Patient();
        copy(request, patient);
        patient.setUser(user);
        patient.setCreatedAt(LocalDateTime.now(clock));
        return patientRepository.save(patient);
    }

    @Transactional(readOnly = true)
    public PageResponse<PatientResponse> search(String term, Gender gender, String bloodGroup, Long doctorId,
                                               Pageable pageable) {
        Long scopedDoctorId = resolveDoctorScope(doctorId);
        Specification<Patient> spec = PatientSpecifications.matching(term, gender, bloodGroup);
        if (scopedDoctorId != null) {
            // "My patients" is the same list endpoint with a doctor filter, so the
            // doctor-scoped rule lives in one place.
            spec = spec.and(DoctorPatientSpecifications.treatedByDoctor(scopedDoctorId));
        }
        return PageResponse.of(patientRepository.findAll(spec, pageable), this::toResponse);
    }

    @Transactional(readOnly = true)
    public PatientResponse detail(Long patientId) {
        if (!accessControl.canReadPatient(patientId)) {
            throw ApiRequestException.forbidden("This patient is not one of yours");
        }
        return toResponse(find(patientId));
    }

    @Transactional(readOnly = true)
    public PatientResponse me() {
        return toResponse(accessControl.currentPatient());
    }

    @Transactional
    public PatientResponse update(Long patientId, PatientRequest request) {
        requireStaff();
        Patient patient = find(patientId);
        if (!patient.getEmail().equalsIgnoreCase(request.email())
                && patientRepository.findByEmailIgnoreCase(request.email()).isPresent()) {
            throw ApiRequestException.conflict("Another patient already uses that email");
        }
        copy(request, patient);
        return toResponse(patientRepository.save(patient));
    }

    /**
     * A patient may fix their own contact details but not their clinical profile:
     * date of birth, gender and allergies stay reception-desk controlled.
     */
    @Transactional
    public PatientResponse updateContact(Long patientId, UpdateContactRequest request) {
        AuthPrincipal caller = accessControl.currentPrincipal();
        Patient patient = find(patientId);
        boolean self = caller.role() == Role.PATIENT
                && patient.getId().equals(accessControl.currentPatient().getId());
        if (!self && !isStaff(caller.role())) {
            throw ApiRequestException.forbidden("Only the patient or the reception desk can edit contact details");
        }
        if (!patient.getEmail().equalsIgnoreCase(request.email())
                && patientRepository.findByEmailIgnoreCase(request.email()).isPresent()) {
            throw ApiRequestException.conflict("Another patient already uses that email");
        }
        patient.setPhone(request.phone());
        patient.setEmail(request.email());
        patient.setAddress(request.address());
        if (self) {
            auditService.record("WRITE", "PATIENT_CONTACT", String.valueOf(patientId),
                    "Updated by the patient");
        }
        return toResponse(patientRepository.save(patient));
    }

    private Patient find(Long patientId) {
        return patientRepository.findById(patientId)
                .orElseThrow(() -> ApiRequestException.notFound("Patient " + patientId + " not found"));
    }

    private void requireStaff() {
        if (!isStaff(accessControl.currentPrincipal().role())) {
            throw ApiRequestException.forbidden("Only the reception desk or an administrator can do this");
        }
    }

    /**
     * A doctor is always scoped to their own patients, whether or not they asked for
     * a filter: trusting the client to send the scope would fail open the moment a
     * front end forgets it.
     */
    private Long resolveDoctorScope(Long doctorId) {
        Role role = accessControl.currentPrincipal().role();
        if (isStaff(role)) {
            return doctorId;
        }
        if (role == Role.PATIENT) {
            throw ApiRequestException.forbidden("Patients read their own file through /api/patients/me");
        }
        Long ownId = accessControl.currentDoctor().getId();
        if (doctorId != null && !doctorId.equals(ownId)) {
            throw ApiRequestException.forbidden("Doctors can only list their own patients");
        }
        return ownId;
    }

    private static boolean isStaff(Role role) {
        return role == Role.RECEPTIONIST || role == Role.ADMIN;
    }

    private static void copy(PatientRequest request, Patient patient) {
        patient.setName(request.name());
        patient.setDateOfBirth(request.dateOfBirth());
        patient.setGender(request.gender());
        patient.setPhone(request.phone());
        patient.setEmail(request.email());
        patient.setBloodGroup(request.bloodGroup() == null ? null : request.bloodGroup().toUpperCase());
        patient.setAddress(request.address());
        patient.setAllergies(request.allergies());
    }

    private PatientResponse toResponse(Patient patient) {
        return new PatientResponse(
                patient.getId(),
                patient.getName(),
                patient.getDateOfBirth(),
                Period.between(patient.getDateOfBirth(), LocalDate.now(clock)).getYears(),
                patient.getGender(),
                patient.getPhone(),
                patient.getEmail(),
                patient.getBloodGroup(),
                patient.getAddress(),
                patient.getAllergies(),
                patient.getUser() != null,
                patient.getCreatedAt());
    }
}
