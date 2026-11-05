package com.utkarsh.hms.auth.security;

import com.utkarsh.hms.appointment.repository.AppointmentRepository;
import com.utkarsh.hms.common.Role;
import com.utkarsh.hms.common.exception.ApiRequestException;
import com.utkarsh.hms.doctor.entity.Doctor;
import com.utkarsh.hms.doctor.repository.DoctorRepository;
import com.utkarsh.hms.patient.entity.Patient;
import com.utkarsh.hms.patient.repository.PatientRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.security.authentication.UsernamePasswordAuthenticationToken;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.core.context.SecurityContextHolder;

import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/**
 * The row-level half of role-based access: global roles decide which endpoints a
 * caller reaches, these tests pin down whether the specific row is theirs.
 */
@ExtendWith(MockitoExtension.class)
class AccessControlTest {

    private static final long PATIENT_USER_ID = 11L;
    private static final long DOCTOR_USER_ID = 22L;
    private static final long OWN_PATIENT_ID = 100L;
    private static final long OTHER_PATIENT_ID = 200L;
    private static final long OWN_DOCTOR_ID = 7L;

    @Mock
    private PatientRepository patientRepository;

    @Mock
    private DoctorRepository doctorRepository;

    @Mock
    private AppointmentRepository appointmentRepository;

    private AccessControl accessControl;

    @BeforeEach
    void setUp() {
        accessControl = new AccessControl(patientRepository, doctorRepository, appointmentRepository);
    }

    @AfterEach
    void tearDown() {
        SecurityContextHolder.clearContext();
    }

    @Test
    @DisplayName("admin and reception read any patient row")
    void staffReadEveryPatient() {
        signIn(999L, Role.ADMIN);
        assertThat(accessControl.canReadPatient(OTHER_PATIENT_ID)).isTrue();

        signIn(998L, Role.RECEPTIONIST);
        assertThat(accessControl.canReadPatient(OTHER_PATIENT_ID)).isTrue();
    }

    @Test
    @DisplayName("a patient reads only their own row")
    void patientReadsOnlySelf() {
        signIn(PATIENT_USER_ID, Role.PATIENT);
        when(patientRepository.findByUserId(PATIENT_USER_ID)).thenReturn(Optional.of(patient(OWN_PATIENT_ID)));

        assertThat(accessControl.canReadPatient(OWN_PATIENT_ID)).isTrue();
        assertThat(accessControl.canReadPatient(OTHER_PATIENT_ID)).isFalse();
    }

    @Test
    @DisplayName("a doctor reads a patient only once an appointment exists between them")
    void doctorReadsSeenPatientsOnly() {
        signIn(DOCTOR_USER_ID, Role.DOCTOR);
        when(doctorRepository.findByUserId(DOCTOR_USER_ID)).thenReturn(Optional.of(doctor(OWN_DOCTOR_ID)));
        when(appointmentRepository.existsByDoctorIdAndPatientId(OWN_DOCTOR_ID, OWN_PATIENT_ID)).thenReturn(true);
        when(appointmentRepository.existsByDoctorIdAndPatientId(OWN_DOCTOR_ID, OTHER_PATIENT_ID)).thenReturn(false);

        assertThat(accessControl.canReadPatient(OWN_PATIENT_ID)).isTrue();
        assertThat(accessControl.canReadPatient(OTHER_PATIENT_ID)).isFalse();
    }

    @Test
    @DisplayName("a doctor account with no profile behind it grants nothing")
    void doctorWithoutProfileSeesNobody() {
        signIn(DOCTOR_USER_ID, Role.DOCTOR);
        when(doctorRepository.findByUserId(DOCTOR_USER_ID)).thenReturn(Optional.empty());

        assertThat(accessControl.canReadPatient(OWN_PATIENT_ID)).isFalse();
    }

    @Test
    @DisplayName("an unauthenticated caller is forbidden rather than a null principal")
    void anonymousIsRejected() {
        assertThatThrownBy(() -> accessControl.canReadPatient(OWN_PATIENT_ID))
                .isInstanceOf(ApiRequestException.class)
                .hasMessage("Not authenticated");
    }

    @Test
    @DisplayName("currentPatient fails loudly when the account has no patient profile")
    void currentPatientNeedsProfile() {
        signIn(PATIENT_USER_ID, Role.PATIENT);
        when(patientRepository.findByUserId(PATIENT_USER_ID)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> accessControl.currentPatient())
                .isInstanceOfSatisfying(ApiRequestException.class, ex -> {
                    assertThat(ex.getStatus()).isEqualTo(403);
                    assertThat(ex).hasMessage("No patient profile is linked to this account");
                });
    }

    @Test
    @DisplayName("isSelf only matches the caller's own role and row")
    void selfChecksAreRoleScoped() {
        signIn(PATIENT_USER_ID, Role.PATIENT);
        when(patientRepository.findByUserId(PATIENT_USER_ID)).thenReturn(Optional.of(patient(OWN_PATIENT_ID)));
        assertThat(accessControl.isSelfPatient(OWN_PATIENT_ID)).isTrue();
        assertThat(accessControl.isSelfPatient(OTHER_PATIENT_ID)).isFalse();
        // a patient is never "self doctor", whatever id is probed
        assertThat(accessControl.isSelfDoctor(OWN_DOCTOR_ID)).isFalse();

        SecurityContextHolder.clearContext();
        signIn(DOCTOR_USER_ID, Role.DOCTOR);
        when(doctorRepository.findByUserId(DOCTOR_USER_ID)).thenReturn(Optional.of(doctor(OWN_DOCTOR_ID)));
        assertThat(accessControl.isSelfDoctor(OWN_DOCTOR_ID)).isTrue();
        assertThat(accessControl.isSelfDoctor(8L)).isFalse();
    }

    private static void signIn(Long userId, Role role) {
        AuthPrincipal principal = new AuthPrincipal(userId, "user" + userId + "@example.com", role);
        SecurityContextHolder.getContext().setAuthentication(new UsernamePasswordAuthenticationToken(
                principal, "redacted", List.of(new SimpleGrantedAuthority("ROLE_" + role.name()))));
    }

    private static Patient patient(Long id) {
        Patient patient = new Patient();
        patient.setId(id);
        return patient;
    }

    private static Doctor doctor(Long id) {
        Doctor doctor = new Doctor();
        doctor.setId(id);
        return doctor;
    }
}
