-- Core schema. Written in SQL that both H2 (dev) and MySQL 8 (prod) accept:
-- AUTO_INCREMENT, VARCHAR-backed status columns and plain CHECK constraints.

CREATE TABLE users (
    id                 BIGINT       AUTO_INCREMENT PRIMARY KEY,
    email              VARCHAR(190) NOT NULL,
    password_hash      VARCHAR(100) NOT NULL,
    full_name          VARCHAR(120) NOT NULL,
    role               VARCHAR(20)  NOT NULL,
    enabled            BOOLEAN      NOT NULL DEFAULT TRUE,
    created_at         TIMESTAMP    NOT NULL,
    last_login_at      TIMESTAMP,
    CONSTRAINT uk_users_email UNIQUE (email),
    CONSTRAINT ck_users_role CHECK (role IN ('ADMIN', 'DOCTOR', 'RECEPTIONIST', 'PATIENT'))
);

CREATE TABLE patients (
    id             BIGINT       AUTO_INCREMENT PRIMARY KEY,
    user_id        BIGINT       UNIQUE,
    name           VARCHAR(120) NOT NULL,
    date_of_birth  DATE         NOT NULL,
    gender         VARCHAR(10)  NOT NULL,
    phone          VARCHAR(20)  NOT NULL,
    email          VARCHAR(190) NOT NULL,
    blood_group    VARCHAR(5),
    address        VARCHAR(255),
    allergies      VARCHAR(255),
    created_at     TIMESTAMP    NOT NULL,
    CONSTRAINT fk_patients_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT uk_patients_email UNIQUE (email),
    CONSTRAINT ck_patients_gender CHECK (gender IN ('MALE', 'FEMALE', 'OTHER'))
);

CREATE TABLE doctors (
    id                     BIGINT       AUTO_INCREMENT PRIMARY KEY,
    user_id                BIGINT       UNIQUE,
    name                   VARCHAR(120) NOT NULL,
    specialization         VARCHAR(100) NOT NULL,
    registration_number    VARCHAR(40)  NOT NULL,
    consultation_minutes   INT          NOT NULL,
    consultation_fee       DECIMAL(10, 2) NOT NULL,
    room_number            VARCHAR(20),
    enabled                BOOLEAN      NOT NULL DEFAULT TRUE,
    CONSTRAINT fk_doctors_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT uk_doctors_registration UNIQUE (registration_number),
    CONSTRAINT ck_doctors_duration CHECK (consultation_minutes > 0)
);

-- Weekly recurring working hours. Overlapping blocks for the same weekday are
-- rejected in the service layer, not by the database.
CREATE TABLE doctor_schedules (
    id          BIGINT      AUTO_INCREMENT PRIMARY KEY,
    doctor_id   BIGINT      NOT NULL,
    day_of_week VARCHAR(10) NOT NULL,
    start_time  TIME        NOT NULL,
    end_time    TIME        NOT NULL,
    CONSTRAINT fk_schedules_doctor FOREIGN KEY (doctor_id) REFERENCES doctors (id),
    CONSTRAINT ck_schedules_window CHECK (end_time > start_time)
);

-- One-off absences. Slots inside an approved leave are not offered and cannot
-- be force-booked.
CREATE TABLE doctor_leaves (
    id          BIGINT      AUTO_INCREMENT PRIMARY KEY,
    doctor_id   BIGINT      NOT NULL,
    leave_date  DATE        NOT NULL,
    start_time  TIME        NOT NULL,
    end_time    TIME        NOT NULL,
    reason      VARCHAR(160),
    approved    BOOLEAN     NOT NULL DEFAULT TRUE,
    created_at  TIMESTAMP   NOT NULL,
    CONSTRAINT fk_leaves_doctor FOREIGN KEY (doctor_id) REFERENCES doctors (id)
);

CREATE TABLE appointments (
    id             BIGINT        AUTO_INCREMENT PRIMARY KEY,
    doctor_id      BIGINT        NOT NULL,
    patient_id     BIGINT        NOT NULL,
    slot_start     TIMESTAMP     NOT NULL,
    slot_end       TIMESTAMP     NOT NULL,
    status         VARCHAR(20)   NOT NULL,
    active_status  VARCHAR(20),
    reason         VARCHAR(255),
    created_by     BIGINT,
    cancelled_by   BIGINT,
    cancel_reason  VARCHAR(255),
    created_at     TIMESTAMP     NOT NULL,
    updated_at     TIMESTAMP,
    version        INT           NOT NULL DEFAULT 0,
    CONSTRAINT fk_appointments_doctor FOREIGN KEY (doctor_id) REFERENCES doctors (id),
    CONSTRAINT fk_appointments_patient FOREIGN KEY (patient_id) REFERENCES patients (id),
    CONSTRAINT fk_appointments_creator FOREIGN KEY (created_by) REFERENCES users (id),
    CONSTRAINT fk_appointments_canceller FOREIGN KEY (cancelled_by) REFERENCES users (id),
    -- Safety net behind the pessimistic lock: exactly one live booking per
    -- (doctor, slot). Cancelled rows set active_status to NULL, and NULLs do
    -- not collide, so a freed slot can be re-booked.
    CONSTRAINT uk_appointment_slot_live UNIQUE (doctor_id, slot_start, active_status),
    CONSTRAINT ck_appointment_status CHECK (status IN ('SCHEDULED', 'COMPLETED', 'CANCELLED', 'NO_SHOW'))
);

CREATE TABLE medical_records (
    id                BIGINT         AUTO_INCREMENT PRIMARY KEY,
    appointment_id    BIGINT         NOT NULL UNIQUE,
    patient_id        BIGINT         NOT NULL,
    doctor_id         BIGINT         NOT NULL,
    vitals            VARCHAR(255),
    diagnosis         VARCHAR(255)   NOT NULL,
    notes             VARCHAR(2000),
    prescription      VARCHAR(2000),
    follow_up_date    DATE,
    recorded_by       BIGINT         NOT NULL,
    created_at        TIMESTAMP      NOT NULL,
    updated_at        TIMESTAMP,
    version           INT            NOT NULL DEFAULT 0,
    CONSTRAINT fk_record_appointment FOREIGN KEY (appointment_id) REFERENCES appointments (id),
    CONSTRAINT fk_record_patient FOREIGN KEY (patient_id) REFERENCES patients (id),
    CONSTRAINT fk_record_doctor FOREIGN KEY (doctor_id) REFERENCES doctors (id),
    CONSTRAINT fk_record_author FOREIGN KEY (recorded_by) REFERENCES users (id)
);

-- One catalogue of things the hospital can charge for, covering procedures,
-- consumables and investigations. Pharmacy stock is deliberately out of scope,
-- so this is a price list, not an inventory.
CREATE TABLE billable_items (
    id          BIGINT         AUTO_INCREMENT PRIMARY KEY,
    code        VARCHAR(30)    NOT NULL,
    name        VARCHAR(120)   NOT NULL,
    category    VARCHAR(20)    NOT NULL,
    unit_price  DECIMAL(10, 2) NOT NULL,
    active      BOOLEAN        NOT NULL DEFAULT TRUE,
    CONSTRAINT uk_billable_code UNIQUE (code),
    CONSTRAINT ck_billable_category CHECK (category IN ('PROCEDURE', 'CONSUMABLE', 'INVESTIGATION'))
);

CREATE TABLE invoices (
    id             BIGINT          AUTO_INCREMENT PRIMARY KEY,
    appointment_id BIGINT          NOT NULL UNIQUE,
    patient_id     BIGINT          NOT NULL,
    invoice_number VARCHAR(30)     NOT NULL,
    status         VARCHAR(10)     NOT NULL DEFAULT 'UNPAID',
    total_amount   DECIMAL(10, 2)  NOT NULL DEFAULT 0,
    paid_at        TIMESTAMP,
    payment_method VARCHAR(20),
    created_at     TIMESTAMP       NOT NULL,
    updated_at     TIMESTAMP,
    CONSTRAINT fk_invoices_appointment FOREIGN KEY (appointment_id) REFERENCES appointments (id),
    CONSTRAINT fk_invoices_patient FOREIGN KEY (patient_id) REFERENCES patients (id),
    CONSTRAINT uk_invoices_number UNIQUE (invoice_number),
    CONSTRAINT ck_invoices_status CHECK (status IN ('UNPAID', 'PAID', 'VOID'))
);

-- Lines store the catalogue code, description and price as they were at billing
-- time. A later price change must never rewrite an already issued invoice.
CREATE TABLE invoice_items (
    id                 BIGINT          AUTO_INCREMENT PRIMARY KEY,
    invoice_id         BIGINT          NOT NULL,
    billable_item_code VARCHAR(30),
    description        VARCHAR(160)    NOT NULL,
    quantity           INT             NOT NULL,
    unit_price         DECIMAL(10, 2)  NOT NULL,
    line_amount        DECIMAL(10, 2)  NOT NULL,
    CONSTRAINT fk_items_invoice FOREIGN KEY (invoice_id) REFERENCES invoices (id),
    CONSTRAINT ck_items_quantity CHECK (quantity > 0)
);

-- Every read of a medical record is captured, not only writes.
CREATE TABLE audit_logs (
    id            BIGINT       AUTO_INCREMENT PRIMARY KEY,
    actor_user_id BIGINT,
    actor_role    VARCHAR(20),
    action        VARCHAR(10)  NOT NULL,
    resource_type VARCHAR(40)  NOT NULL,
    resource_id   VARCHAR(40)  NOT NULL,
    details       VARCHAR(500),
    source_ip     VARCHAR(45),
    occurred_at   TIMESTAMP    NOT NULL
);

CREATE TABLE refresh_tokens (
    id          BIGINT       AUTO_INCREMENT PRIMARY KEY,
    user_id     BIGINT       NOT NULL,
    token_hash  VARCHAR(64)  NOT NULL,
    expires_at  TIMESTAMP    NOT NULL,
    revoked     BOOLEAN      NOT NULL DEFAULT FALSE,
    created_at  TIMESTAMP    NOT NULL,
    CONSTRAINT fk_refresh_user FOREIGN KEY (user_id) REFERENCES users (id),
    CONSTRAINT uk_refresh_token UNIQUE (token_hash)
);
