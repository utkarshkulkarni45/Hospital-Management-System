package com.utkarsh.hms.appointment;

import com.utkarsh.hms.appointment.entity.Appointment;
import com.utkarsh.hms.appointment.entity.AppointmentStatus;
import com.utkarsh.hms.appointment.repository.AppointmentRepository;
import com.utkarsh.hms.appointment.service.AppointmentSpecifications;
import com.utkarsh.hms.doctor.entity.Doctor;
import com.utkarsh.hms.doctor.repository.DoctorRepository;
import com.utkarsh.hms.patient.entity.Gender;
import com.utkarsh.hms.patient.entity.Patient;
import com.utkarsh.hms.patient.repository.PatientRepository;
import jakarta.persistence.EntityManager;
import org.hibernate.Hibernate;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * {@code GET /api/appointments} maps a doctor name and a patient name per row.
 * With {@code open-in-view: false} a lazy association there is an extra select
 * per row, so the page query must arrive with both already attached. Removing
 * the {@code @EntityGraph} from the repository makes every assertion below fail.
 *
 * <p>The entities are persisted and then detached, because a still-managed
 * instance would answer from the persistence context and hide the problem.
 */
@SpringBootTest(properties = "spring.profiles.active=no-seed")
@Transactional
class AppointmentPageFetchTest {

    private static final LocalDateTime SLOT = LocalDateTime.of(LocalDate.now().plusDays(3), LocalTime.of(10, 0));

    @Autowired
    private AppointmentRepository appointmentRepository;

    @Autowired
    private DoctorRepository doctorRepository;

    @Autowired
    private PatientRepository patientRepository;

    @Autowired
    private EntityManager entityManager;

    @Test
    @DisplayName("a page of appointments arrives with its doctor and patient attached")
    void pageFetchesDoctorAndPatientNamesWithTheRows() {
        Doctor doctor = doctor("Dr. Fetch Graph", "MC-FETCH-1");
        Patient patient = patient("Fetch Graph Patient", "fetch.graph@example.com");
        for (int index = 0; index < 3; index++) {
            appointmentRepository.save(appointment(doctor, patient, SLOT.plusMinutes(15L * index)));
        }
        entityManager.flush();
        entityManager.clear();

        Page<Appointment> page = appointmentRepository.findAll(
                AppointmentSpecifications.filtered(null, doctor.getId(), null, null, null),
                PageRequest.of(0, 10));

        assertThat(page.getContent()).hasSize(3);
        assertThat(page.getContent()).allSatisfy(row -> {
            assertThat(Hibernate.isInitialized(row.getDoctor()))
                    .as("doctor must be fetched with the page, not loaded per row")
                    .isTrue();
            assertThat(Hibernate.isInitialized(row.getPatient()))
                    .as("patient must be fetched with the page, not loaded per row")
                    .isTrue();
            assertThat(row.getDoctor().getName()).isNotBlank();
            assertThat(row.getPatient().getName()).isNotBlank();
        });
    }

    private Doctor doctor(String name, String registrationNumber) {
        Doctor doctor = new Doctor();
        doctor.setName(name);
        doctor.setSpecialization("General Medicine");
        doctor.setRegistrationNumber(registrationNumber);
        doctor.setConsultationMinutes(15);
        doctor.setConsultationFee(new BigDecimal("500.00"));
        return doctorRepository.save(doctor);
    }

    private Patient patient(String name, String email) {
        Patient patient = new Patient();
        patient.setName(name);
        patient.setDateOfBirth(LocalDate.of(1990, 1, 1));
        patient.setGender(Gender.OTHER);
        patient.setPhone("+919800000000");
        patient.setEmail(email);
        patient.setCreatedAt(LocalDateTime.now());
        return patientRepository.save(patient);
    }

    private Appointment appointment(Doctor doctor, Patient patient, LocalDateTime start) {
        Appointment appointment = new Appointment();
        appointment.setDoctor(doctor);
        appointment.setPatient(patient);
        appointment.setSlotStart(start);
        appointment.setSlotEnd(start.plusMinutes(15));
        appointment.setStatus(AppointmentStatus.SCHEDULED);
        appointment.setReason("Fetch graph check");
        return appointment;
    }
}
