package com.utkarsh.hms.config;

import com.utkarsh.hms.appointment.entity.Appointment;
import com.utkarsh.hms.appointment.entity.AppointmentStatus;
import com.utkarsh.hms.appointment.repository.AppointmentRepository;
import com.utkarsh.hms.auth.entity.User;
import com.utkarsh.hms.auth.repository.UserRepository;
import com.utkarsh.hms.billing.entity.BillableCategory;
import com.utkarsh.hms.billing.entity.BillableItem;
import com.utkarsh.hms.billing.entity.Invoice;
import com.utkarsh.hms.billing.entity.InvoiceItem;
import com.utkarsh.hms.billing.entity.InvoiceStatus;
import com.utkarsh.hms.billing.entity.PaymentMethod;
import com.utkarsh.hms.billing.repository.BillableItemRepository;
import com.utkarsh.hms.billing.repository.InvoiceRepository;
import com.utkarsh.hms.common.Role;
import com.utkarsh.hms.doctor.entity.Doctor;
import com.utkarsh.hms.doctor.entity.DoctorLeave;
import com.utkarsh.hms.doctor.entity.DoctorSchedule;
import com.utkarsh.hms.doctor.repository.DoctorLeaveRepository;
import com.utkarsh.hms.doctor.repository.DoctorRepository;
import com.utkarsh.hms.doctor.repository.DoctorScheduleRepository;
import com.utkarsh.hms.patient.entity.Gender;
import com.utkarsh.hms.patient.entity.Patient;
import com.utkarsh.hms.patient.repository.PatientRepository;
import com.utkarsh.hms.record.entity.MedicalRecord;
import com.utkarsh.hms.record.repository.MedicalRecordRepository;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.annotation.Profile;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Clock;
import java.time.DayOfWeek;
import java.time.LocalDate;
import java.time.LocalDateTime;
import java.time.LocalTime;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Random;
import java.util.Set;

/**
 * Fake data for the dev profile so the API is demoable the moment it starts.
 * Every name, phone number and email here is invented: no real patient may ever
 * be entered into this project, which is why the seed lives in code and not in a
 * fixture file someone might paste production rows into.
 */
@Component
@Profile("dev")
public class DevDataLoader implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(DevDataLoader.class);

    /** Documented in the README; dev only, and BCrypt-hashed like any real password. */
    public static final String DEV_PASSWORD = "Hospital@2026";

    private static final String[] SPECIALIZATIONS = {
            "Cardiology", "Orthopaedics", "Dermatology", "Paediatrics",
            "General Medicine", "ENT", "Neurology", "Ophthalmology"
    };

    private static final String[] FIRST_NAMES = {
            "Aarav", "Diya", "Kabir", "Meera", "Rohan", "Sara", "Vihaan", "Ananya",
            "Arjun", "Isha", "Neel", "Tara", "Yash", "Kavya", "Rehan", "Priya"
    };

    private static final String[] LAST_NAMES = {
            "Sharma", "Iyer", "Khan", "Reddy", "Dutta", "Menon", "Patel", "Nair"
    };

    private final Random random = new Random(20261104L);

    /** Guards the seed against violating the same uniqueness rules the app enforces. */
    private final Set<String> takenDoctorSlots = new HashSet<>();
    private final Set<String> takenPatientSlots = new HashSet<>();

    private final UserRepository userRepository;
    private final PatientRepository patientRepository;
    private final DoctorRepository doctorRepository;
    private final DoctorScheduleRepository scheduleRepository;
    private final DoctorLeaveRepository leaveRepository;
    private final AppointmentRepository appointmentRepository;
    private final MedicalRecordRepository recordRepository;
    private final InvoiceRepository invoiceRepository;
    private final BillableItemRepository billableItemRepository;
    private final PasswordEncoder passwordEncoder;
    private final Clock clock;

    public DevDataLoader(UserRepository userRepository,
                         PatientRepository patientRepository,
                         DoctorRepository doctorRepository,
                         DoctorScheduleRepository scheduleRepository,
                         DoctorLeaveRepository leaveRepository,
                         AppointmentRepository appointmentRepository,
                         MedicalRecordRepository recordRepository,
                         InvoiceRepository invoiceRepository,
                         BillableItemRepository billableItemRepository,
                         PasswordEncoder passwordEncoder,
                         Clock clock) {
        this.userRepository = userRepository;
        this.patientRepository = patientRepository;
        this.doctorRepository = doctorRepository;
        this.scheduleRepository = scheduleRepository;
        this.leaveRepository = leaveRepository;
        this.appointmentRepository = appointmentRepository;
        this.recordRepository = recordRepository;
        this.invoiceRepository = invoiceRepository;
        this.billableItemRepository = billableItemRepository;
        this.passwordEncoder = passwordEncoder;
        this.clock = clock;
    }

    @Override
    @Transactional
    public void run(ApplicationArguments args) {
        if (userRepository.count() > 0) {
            log.info("Seed skipped, the database already has {} users", userRepository.count());
            return;
        }
        LocalDateTime now = LocalDateTime.now(clock);
        seedCatalogue();
        List<Doctor> doctors = seedDoctors(now);
        List<Patient> patients = seedPatients(now);
        List<User> receptionists = seedReceptionists(now);
        seedHistory(doctors, patients, receptionists.get(0), now);
        seedUpcoming(doctors, patients);
        log.info("Seeded {} doctors, {} patients and {} appointments (all fake)",
                doctors.size(), patients.size(), appointmentRepository.count());
    }

    private void seedCatalogue() {
        billableItemRepository.saveAll(List.of(
                new BillableItem("ECG", "Electrocardiogram", BillableCategory.INVESTIGATION,
                        new BigDecimal("450.00")),
                new BillableItem("CBC", "Complete blood count", BillableCategory.INVESTIGATION,
                        new BigDecimal("350.00")),
                new BillableItem("XRAY_CHEST", "Chest X-ray", BillableCategory.INVESTIGATION,
                        new BigDecimal("700.00")),
                new BillableItem("DRESSING", "Wound dressing", BillableCategory.PROCEDURE,
                        new BigDecimal("250.00")),
                new BillableItem("NEBULISATION", "Nebulisation session", BillableCategory.PROCEDURE,
                        new BigDecimal("300.00")),
                new BillableItem("PARACETAMOL", "Paracetamol 500 mg (10 tablets)", BillableCategory.CONSUMABLE,
                        new BigDecimal("60.00")),
                new BillableItem("AMOXICILLIN", "Amoxicillin 250 mg (10 capsules)", BillableCategory.CONSUMABLE,
                        new BigDecimal("120.00"))));
    }

    private List<Doctor> seedDoctors(LocalDateTime now) {
        List<Doctor> doctors = new ArrayList<>();
        for (int index = 0; index < SPECIALIZATIONS.length; index++) {
            String name = "Dr. " + FIRST_NAMES[index] + " " + LAST_NAMES[index % LAST_NAMES.length];
            User account = userRepository.save(account("doctor" + (index + 1), name, Role.DOCTOR, now));

            Doctor doctor = new Doctor();
            doctor.setUser(account);
            doctor.setName(name);
            doctor.setSpecialization(SPECIALIZATIONS[index]);
            doctor.setRegistrationNumber("MC-" + (100000 + index));
            doctor.setConsultationMinutes(new int[]{15, 20, 30, 30, 20, 15, 30, 20}[index]);
            doctor.setConsultationFee(new BigDecimal[]{
                    new BigDecimal("600.00"), new BigDecimal("700.00"), new BigDecimal("900.00"),
                    new BigDecimal("800.00"), new BigDecimal("500.00"), new BigDecimal("550.00"),
                    new BigDecimal("1000.00"), new BigDecimal("750.00")}[index]);
            doctor.setRoomNumber("R-" + (101 + index));
            doctors.add(doctorRepository.save(doctor));

            // Two blocks on most weekdays create a real lunch break between them,
            // which is what makes 13:00-14:00 unbookable without any extra rule.
            for (DayOfWeek day : DayOfWeek.values()) {
                if (day == DayOfWeek.SUNDAY && index % 2 == 0) {
                    continue;
                }
                scheduleRepository.save(new DoctorSchedule(doctor, day, LocalTime.of(9, 0), LocalTime.of(13, 0)));
                if (day != DayOfWeek.SATURDAY) {
                    scheduleRepository.save(new DoctorSchedule(doctor, day, LocalTime.of(14, 0), LocalTime.of(17, 0)));
                }
            }
        }
        // One doctor is on leave mid-week so the availability feed has something to hide.
        Doctor onLeave = doctors.get(1);
        LocalDate leaveDay = now.toLocalDate().plusDays(2);
        leaveRepository.save(new DoctorLeave(onLeave, leaveDay, LocalTime.of(9, 0), LocalTime.of(13, 0),
                "Conference", now));
        return doctors;
    }

    private List<Patient> seedPatients(LocalDateTime now) {
        List<Patient> patients = new ArrayList<>();
        for (int index = 0; index < 16; index++) {
            String name = FIRST_NAMES[index] + " " + LAST_NAMES[index % LAST_NAMES.length];
            String email = "patient" + (index + 1) + "@example.com";
            // The first four patients also have logins so the role rules can be demoed.
            User account = index < 4
                    ? userRepository.save(account("patient" + (index + 1), name, Role.PATIENT, now))
                    : null;
            Patient patient = new Patient();
            patient.setUser(account);
            patient.setName(name);
            patient.setDateOfBirth(LocalDate.of(1960 + random.nextInt(45), 1 + random.nextInt(12),
                    1 + random.nextInt(28)));
            patient.setGender(index % 3 == 0 ? Gender.FEMALE : index % 3 == 1 ? Gender.MALE : Gender.OTHER);
            patient.setPhone("+9198" + String.format("%08d", 10000000 + index));
            patient.setEmail(email);
            patient.setBloodGroup(new String[]{"A+", "B+", "O+", "AB+", "A-", "O-"}[index % 6]);
            patient.setAddress((index + 1) + " Sample Street, Example City");
            patient.setAllergies(index % 4 == 0 ? "Penicillin" : null);
            patient.setCreatedAt(now);
            patients.add(patientRepository.save(patient));
        }
        return patients;
    }

    private List<User> seedReceptionists(LocalDateTime now) {
        userRepository.save(account("admin", "Hospital Administrator", Role.ADMIN, now));
        return List.of(
                userRepository.save(account("reception", "Front Desk", Role.RECEPTIONIST, now)),
                userRepository.save(account("reception2", "Back Desk", Role.RECEPTIONIST, now)));
    }

    /** Past visits with a clinical record and a bill, so history and billing have content. */
    private void seedHistory(List<Doctor> doctors, List<Patient> patients, User receptionist, LocalDateTime now) {
        int completed = 0;
        int cursor = 0;
        for (int dayOffset = 14; dayOffset >= 1 && completed < 12; dayOffset--) {
            LocalDate date = now.toLocalDate().minusDays(dayOffset);
            for (Doctor doctor : doctors) {
                if (completed >= 12) {
                    break;
                }
                LocalDateTime start = pickSlot(doctor, date, cursor++);
                if (start == null || start.isAfter(now)) {
                    continue;
                }
                Patient patient = nextPatient(patients, cursor, start);
                if (patient == null) {
                    continue;
                }
                Appointment appointment = book(doctor, patient, start, receptionist.getId(),
                        "Follow-up consultation");
                appointment.setStatus(AppointmentStatus.COMPLETED);
                appointmentRepository.save(appointment);
                seedRecordAndInvoice(appointment, doctor, patient, now);
                completed++;
            }
        }
    }

    /** Future booked slots, so the day sheet and the 409 path both have content. */
    private void seedUpcoming(List<Doctor> doctors, List<Patient> patients) {
        User receptionist = userRepository.findByEmailIgnoreCase("reception@example.com")
                .orElseThrow(() -> new IllegalStateException("Seeded receptionist is missing"));
        LocalDateTime now = LocalDateTime.now(clock);
        int cursor = 0;
        for (int dayOffset = 1; dayOffset <= 5 && cursor < 40; dayOffset++) {
            LocalDate date = now.toLocalDate().plusDays(dayOffset);
            for (Doctor doctor : doctors) {
                LocalDateTime start = pickSlot(doctor, date, cursor++);
                if (start == null || start.isBefore(now)) {
                    continue;
                }
                Patient patient = nextPatient(patients, cursor, start);
                if (patient == null) {
                    continue;
                }
                book(doctor, patient, start, receptionist.getId(), "New consultation");
            }
        }
    }

    /**
     * Walks the doctor's own slot grid and returns the n-th slot that nobody has
     * taken yet, so the seed can never break the uniqueness rule it is testing.
     */
    private LocalDateTime pickSlot(Doctor doctor, LocalDate date, int ordinal) {
        List<LocalTime> starts = new ArrayList<>();
        for (DoctorSchedule block : blockStarts(doctor, date)) {
            LocalTime cursor = block.getStartTime();
            while (!cursor.plusMinutes(doctor.getConsultationMinutes()).isAfter(block.getEndTime())) {
                starts.add(cursor);
                cursor = cursor.plusMinutes(doctor.getConsultationMinutes());
            }
        }
        if (starts.isEmpty()) {
            return null;
        }
        for (int attempt = 0; attempt < starts.size(); attempt++) {
            LocalTime candidate = starts.get((ordinal + attempt) % starts.size());
            LocalDateTime start = date.atTime(candidate);
            if (!onLeave(doctor, start) && takenDoctorSlots.add(doctor.getId() + "|" + start)) {
                return start;
            }
        }
        return null;
    }

    /** Round-robin patient choice, refusing a patient who is already busy at that minute. */
    private Patient nextPatient(List<Patient> patients, int ordinal, LocalDateTime start) {
        for (int attempt = 0; attempt < patients.size(); attempt++) {
            Patient patient = patients.get((ordinal + attempt) % patients.size());
            if (takenPatientSlots.add(patient.getId() + "|" + start)) {
                return patient;
            }
        }
        return null;
    }

    private List<DoctorSchedule> blockStarts(Doctor doctor, LocalDate date) {
        return scheduleRepository.findByDoctorIdAndDayOfWeek(doctor.getId(), date.getDayOfWeek()).stream()
                .sorted(java.util.Comparator.comparing(DoctorSchedule::getStartTime))
                .toList();
    }

    private boolean onLeave(Doctor doctor, LocalDateTime start) {
        LocalDate date = start.toLocalDate();
        return leaveRepository.findByDoctorIdAndLeaveDateAndApprovedTrue(doctor.getId(), date).stream()
                .anyMatch(leave -> {
                    LocalDateTime leaveStart = date.atTime(leave.getStartTime());
                    LocalDateTime leaveEnd = date.atTime(leave.getEndTime());
                    return !start.isBefore(leaveStart) && start.isBefore(leaveEnd);
                });
    }

    private Appointment book(Doctor doctor, Patient patient, LocalDateTime start, Long createdByUserId,
                             String reason) {
        Appointment appointment = new Appointment();
        appointment.setDoctor(doctor);
        appointment.setPatient(patient);
        appointment.setSlotStart(start);
        appointment.setSlotEnd(start.plusMinutes(doctor.getConsultationMinutes()));
        appointment.setStatus(AppointmentStatus.SCHEDULED);
        appointment.setReason(reason);
        appointment.setCreatedByUserId(createdByUserId);
        return appointmentRepository.save(appointment);
    }

    private void seedRecordAndInvoice(Appointment appointment, Doctor doctor, Patient patient,
                                      LocalDateTime now) {
        MedicalRecord record = new MedicalRecord();
        record.setAppointment(appointment);
        record.setPatient(patient);
        record.setDoctor(doctor);
        record.setVitals("BP 120/80, pulse 78/min, temp 98.4F");
        record.setDiagnosis("Type 2 diabetes, stable on current medication");
        record.setNotes("Patient reports good compliance. Advised to continue diet changes.");
        record.setPrescription("Metformin 500 mg twice daily for 30 days");
        record.setFollowUpDate(appointment.getSlotStart().toLocalDate().plusDays(60));
        record.setRecordedByUserId(doctor.getUser().getId());
        recordRepository.save(record);

        Invoice invoice = new Invoice();
        invoice.setAppointment(appointment);
        invoice.setPatient(patient);
        invoice.setInvoiceNumber("INV-%d-%06d".formatted(now.getYear(), appointment.getId()));
        invoice.addItem(new InvoiceItem(null, "Consultation - " + doctor.getName()
                + " (" + doctor.getConsultationMinutes() + " min)", 1, doctor.getConsultationFee()));
        if (random.nextBoolean()) {
            BillableItem item = billableItemRepository.findByCode("CBC")
                    .orElseThrow(() -> new IllegalStateException("Seeded catalogue must contain CBC"));
            invoice.addItem(new InvoiceItem(item.getCode(), item.getName(), 1, item.getUnitPrice()));
        }
        boolean paid = random.nextInt(4) > 0;
        invoice.setStatus(paid ? InvoiceStatus.PAID : InvoiceStatus.UNPAID);
        if (paid) {
            invoice.setPaymentMethod(PaymentMethod.values()[random.nextInt(PaymentMethod.values().length)]);
            invoice.setPaidAt(appointment.getSlotEnd().plusMinutes(5));
        }
        invoiceRepository.save(invoice);
    }

    private User account(String localPart, String fullName, Role role, LocalDateTime now) {
        User user = new User(localPart + "@example.com", passwordEncoder.encode(DEV_PASSWORD), fullName, role);
        user.setCreatedAt(now);
        return user;
    }
}
