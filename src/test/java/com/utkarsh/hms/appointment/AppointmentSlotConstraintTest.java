package com.utkarsh.hms.appointment;

import com.utkarsh.hms.appointment.entity.Appointment;
import com.utkarsh.hms.appointment.entity.AppointmentStatus;
import com.utkarsh.hms.appointment.repository.AppointmentRepository;
import com.utkarsh.hms.doctor.entity.Doctor;
import com.utkarsh.hms.doctor.repository.DoctorRepository;
import com.utkarsh.hms.patient.entity.Gender;
import com.utkarsh.hms.patient.entity.Patient;
import com.utkarsh.hms.patient.repository.PatientRepository;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.DynamicPropertyRegistry;
import org.springframework.test.context.DynamicPropertySource;
import org.springframework.transaction.annotation.Transactional;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.mysql.MySQLContainer;

import java.math.BigDecimal;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * The README claims one schema for dev and prod, and claims the unique constraint
 * is what finally stops a double booking. Both claims are only true against the
 * database they will actually run on, so this exercises the real thing: Flyway's
 * portable migrations and the live-slot constraint on MySQL, not on H2.
 *
 * <p>Skipped when Docker is unavailable, which is why the constraint is also
 * covered by the H2-backed checks in the verification script.
 */
@Testcontainers(disabledWithoutDocker = true)
@SpringBootTest(properties = "spring.profiles.active=slot-constraint-it")
class AppointmentSlotConstraintTest {

    private static final LocalDateTime SLOT = LocalDateTime.of(LocalDate.now().plusDays(2), LocalTime.of(10, 0));

    @Container
    static final MySQLContainer MYSQL = new MySQLContainer("mysql:8.4");

    @DynamicPropertySource
    static void datasource(DynamicPropertyRegistry registry) {
        registry.add("spring.datasource.url", MYSQL::getJdbcUrl);
        registry.add("spring.datasource.username", MYSQL::getUsername);
        registry.add("spring.datasource.password", MYSQL::getPassword);
        // application.yml pins the H2 driver for zero-setup dev; this test must not inherit it
        registry.add("spring.datasource.driver-class-name", () -> "com.mysql.cj.jdbc.Driver");
    }

    @Autowired
    private AppointmentRepository appointmentRepository;

    @Autowired
    private DoctorRepository doctorRepository;

    @Autowired
    private PatientRepository patientRepository;

    @Autowired
    private JdbcTemplate jdbcTemplate;

    private Doctor doctor;
    private Patient first;
    private Patient second;

    @BeforeEach
    void seed() {
        cleanUp();
        doctor = doctorRepository.save(doctor("REG-IT-1"));
        first = patientRepository.save(patient("it-first@example.com"));
        second = patientRepository.save(patient("it-second@example.com"));
    }

    @AfterEach
    void cleanUp() {
        jdbcTemplate.update("delete from appointments");
        jdbcTemplate.update("delete from patients");
        jdbcTemplate.update("delete from doctors");
    }

    @Test
    @DisplayName("the same Flyway migrations that run on H2 build the schema on MySQL")
    void migrationsRunOnMysql() {
        Integer applied = jdbcTemplate.queryForObject(
                "select count(*) from flyway_schema_history where success = 1", Integer.class);
        Integer guarded = jdbcTemplate.queryForObject(
                "select count(*) from information_schema.table_constraints"
                        + " where table_schema = database()"
                        + " and constraint_name = 'uk_appointment_slot_live'", Integer.class);

        assertThat(applied).isNotNull().isGreaterThanOrEqualTo(2);
        assertThat(guarded).isEqualTo(1);
    }

    @Test
    @DisplayName("a second live booking for the same doctor and slot is refused by the database")
    void uniqueConstraintRefusesTheSecondLiveBooking() {
        appointmentRepository.saveAndFlush(appointment(doctor, first, SLOT, AppointmentStatus.SCHEDULED));

        Appointment rival = appointment(doctor, second, SLOT, AppointmentStatus.SCHEDULED);
        assertThatThrownBy(() -> appointmentRepository.saveAndFlush(rival))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uk_appointment_slot_live");
        assertThat(appointmentRepository.findByDoctorIdAndSlotStartAndStatus(
                doctor.getId(), SLOT, AppointmentStatus.SCHEDULED)).isPresent();
    }

    @Test
    @DisplayName("two threads booking one slot: exactly one wins")
    void concurrentInsertsLeaveOneLiveBooking() throws Exception {
        AtomicInteger winners = new AtomicInteger();
        CountDownLatch startTogether = new CountDownLatch(1);
        ExecutorService pool = Executors.newFixedThreadPool(2);
        try (pool) {
            List<Future<?>> futures = List.of(
                    pool.submit(() -> winners.addAndGet(tryToBook(first.getId(), startTogether))),
                    pool.submit(() -> winners.addAndGet(tryToBook(second.getId(), startTogether))));
            startTogether.countDown();
            for (Future<?> future : futures) {
                future.get();
            }
        }

        assertThat(winners.get()).isEqualTo(1);
        assertThat(jdbcTemplate.queryForObject(
                "select count(*) from appointments where doctor_id = ? and slot_start = ?"
                        + " and active_status is not null",
                Integer.class, doctor.getId(), SLOT)).isEqualTo(1);
    }

    @Test
    @DisplayName("cancelling frees the slot because active_status becomes null")
    void cancellingFreesTheSlot() {
        Appointment taken = appointmentRepository.saveAndFlush(
                appointment(doctor, first, SLOT, AppointmentStatus.SCHEDULED));

        taken.setStatus(AppointmentStatus.CANCELLED);
        appointmentRepository.saveAndFlush(taken);

        assertThat(appointmentRepository.saveAndFlush(appointment(doctor, second, SLOT, AppointmentStatus.SCHEDULED))
                .getActiveStatus()).isEqualTo("SCHEDULED");
    }

    @Test
    @DisplayName("history rows do not collide: a completed visit leaves the slot open")
    void terminalStatusesDoNotBlockRebooking() {
        appointmentRepository.saveAndFlush(appointment(doctor, first, SLOT, AppointmentStatus.COMPLETED));
        appointmentRepository.saveAndFlush(appointment(doctor, second, SLOT, AppointmentStatus.NO_SHOW));

        assertThat(appointmentRepository.saveAndFlush(
                appointment(doctor, first, SLOT, AppointmentStatus.SCHEDULED)).getStatus())
                .isEqualTo(AppointmentStatus.SCHEDULED);
        assertThat(jdbcTemplate.queryForObject("select count(*) from appointments", Integer.class)).isEqualTo(3);
    }

    @Test
    @Transactional
    @DisplayName("the pessimistic lock query reads back only the live row for a doctor and slot")
    void lockedLookupIgnoresHistory() {
        // SELECT ... FOR UPDATE needs a real transaction, which is how the booking path runs it
        appointmentRepository.saveAndFlush(appointment(doctor, first, SLOT, AppointmentStatus.CANCELLED));
        assertThat(appointmentRepository.findLiveBookingWithLock(doctor.getId(), SLOT)).isEmpty();

        Appointment live = appointmentRepository.saveAndFlush(
                appointment(doctor, first, SLOT, AppointmentStatus.SCHEDULED));
        assertThat(appointmentRepository.findLiveBookingWithLock(doctor.getId(), SLOT)
                .orElseThrow().getId()).isEqualTo(live.getId());
    }

    /**
     * One booking attempt in its own transaction: 1 if the slot was taken, 0 if the
     * database refused it. A loser can surface either as the unique-constraint
     * violation or as a lock deadlock, and both mean the same thing to the caller.
     */
    private int tryToBook(Long patientId, CountDownLatch startTogether) {
        try {
            startTogether.await();
            Appointment appointment = appointment(doctorRepository.findById(doctor.getId()).orElseThrow(),
                    patientRepository.findById(patientId).orElseThrow(), SLOT, AppointmentStatus.SCHEDULED);
            appointmentRepository.saveAndFlush(appointment);
            return 1;
        } catch (DataIntegrityViolationException | PessimisticLockingFailureException lostTheRace) {
            return 0;
        } catch (InterruptedException interrupted) {
            Thread.currentThread().interrupt();
            return 0;
        }
    }

    private static Appointment appointment(Doctor doctor, Patient patient, LocalDateTime start,
                                           AppointmentStatus status) {
        Appointment appointment = new Appointment();
        appointment.setDoctor(doctor);
        appointment.setPatient(patient);
        appointment.setSlotStart(start);
        appointment.setSlotEnd(start.plusMinutes(doctor.getConsultationMinutes()));
        appointment.setStatus(status);
        appointment.setReason("integration test");
        return appointment;
    }

    private static Doctor doctor(String registrationNumber) {
        Doctor doctor = new Doctor();
        doctor.setName("Dr Integration");
        doctor.setSpecialization("General Medicine");
        doctor.setRegistrationNumber(registrationNumber);
        doctor.setConsultationMinutes(30);
        doctor.setConsultationFee(new BigDecimal("500.00"));
        doctor.setEnabled(true);
        return doctor;
    }

    private static Patient patient(String email) {
        Patient patient = new Patient();
        patient.setName("Test Patient");
        patient.setEmail(email);
        patient.setPhone("+919000000000");
        patient.setGender(Gender.OTHER);
        patient.setDateOfBirth(LocalDate.of(1990, 1, 1));
        patient.setCreatedAt(LocalDateTime.now());
        return patient;
    }
}
