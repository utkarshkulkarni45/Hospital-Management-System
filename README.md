# Hospital Management System

Appointment booking that cannot double-book: two patients hitting the same doctor at the same minute is settled by a locked read and a database constraint, not by an unlocked check-then-insert. On top of that core, role-scoped medical records, server-priced billing, and an audit trail that logs reads as well as writes.

![Swagger UI of the running API](docs/swagger-ui.png)

Built as a backend-only project: the API *is* the product, so it is documented with OpenAPI and exercised by a script instead of wrapped in a thin React front end.

## What makes it more than CRUD

Every claim below points at code you can open.

**1. Double-booking prevention — three layers, in this order**

| Layer | Where | What it stops |
| --- | --- | --- |
| Shared slot rules | [`SlotService.requireBookable`](src/main/java/com/utkarsh/hms/appointment/service/SlotService.java) | Requests that were never valid: outside working hours, off-grid, on leave, in the past |
| Pessimistic row lock | [`AppointmentRepository.findLiveBookingWithLock`](src/main/java/com/utkarsh/hms/appointment/repository/AppointmentRepository.java) | Two transactions that both read "slot free" and then both try to insert |
| Unique constraint | `uk_appointment_slot_live (doctor_id, slot_start, active_status)` in [`V1__core_schema.sql`](src/main/resources/db/migration/V1__core_schema.sql) | Everything the first two layers missed, including an application bug |

The constraint has a trick worth explaining: `active_status` is a second column the entity keeps in step with `status`, non-null **only while the appointment is `SCHEDULED`**. NULLs do not collide in a MySQL unique index, so a cancelled slot becomes bookable again while the history row stays in the table. The booking path uses `saveAndFlush` inside the transaction so a collision surfaces as a `409` with a usable message rather than a `500` at commit.

**2. Slot generation from real schedules**

Slots are derived, never stored in advance. A doctor works blocks (`09:00-13:00`, `14:00-17:00`); the break is simply the gap between blocks. The grid is anchored at each block's start and stepped by that doctor's `consultation_minutes` (the dev data mixes 15, 20 and 30), so a 15-minute GP gets a different grid from a 30-minute one, and a slot that would run past the block end is not offered. Leaves, past times, disabled doctors and existing bookings each get their own reason, and the availability feed and the booking path call the *same* rules — so the feed can never advertise a slot that booking then refuses.

**3. Role-based access at two levels**

`SecurityConfig` decides which endpoints a role may reach. [`AccessControl`](src/main/java/com/utkarsh/hms/auth/security/AccessControl.java) decides whether a specific row belongs to the caller: a patient sees only their own records, and a doctor sees a patient only once an appointment exists between them. The "my patients" filter runs as a JPA `Specification` with a subquery, so it stays paginated in the database instead of filtering a page in memory. Administrators are deliberately excluded from reading clinical free text — they get the audit trail instead of the diagnosis.

**4. Audit trail that includes reads**

`@AuditedRecordAccess(action = READ | WRITE)` on a service method is picked up by an `@AfterReturning` advice that writes to `audit_logs` in its own transaction (`REQUIRES_NEW`) and swallows its own failures: if the audit table is unreachable, a clinician still gets the record they asked for.

**5. Centralised error handling**

One [`GlobalExceptionHandler`](src/main/java/com/utkarsh/hms/common/exception/GlobalExceptionHandler.java) maps every failure to a single JSON shape, including the concurrency cases: a lost slot race, a row lock deadlock and an optimistic-lock defeat all become `409` with advice the client can act on. Client mistakes get their own codes instead of a `500` with a stack trace behind it, because with no front end the API's errors are the only UX: a wrong verb is `405` naming the verb that works, a non-JSON body is `415`, a missing required query parameter is `400` naming the parameter, and an unknown path is `404` instead of the static-resource wording Spring throws by default.

**6. Refresh-token rotation with replay detection**

Refresh tokens are opaque random bytes, stored only as SHA-256 hashes. Using one rotates it; presenting a token that was already used revokes every session for that account, because the only realistic way to replay a used token is to have stolen it.

## Modules

- **auth** — register, login, refresh, logout; roles `ADMIN`, `DOCTOR`, `RECEPTIONIST`, `PATIENT`
- **patient** — register, paginated search by name/phone, profile, contact update, history
- **doctor** — profiles, specialisation, working blocks, leaves, enable/disable
- **appointment** — availability feed, booking, reschedule, cancel, complete, no-show, day sheet, search
- **record** — diagnosis, prescription and vitals per visit, with optimistic locking on edits
- **billing** — invoice per visit, catalogue-priced line items, paid/void lifecycle
- **audit** — who touched which record, when, from where

44 documented paths, 50 operations. A patient must give 24 hours' notice to change their own visit; the desk may move or cancel without one. Prices are always taken from the server-side catalogue or the doctor's consultation fee, never from the request body.

## Tech stack

Java 21 · Spring Boot 4.1.2 · Spring Data JPA · Spring Security (stateless JWT, jjwt 0.13.0) · Bean Validation · Flyway · H2 in dev, MySQL 8 in prod · springdoc-openapi 3.2.0 · JUnit 5, Mockito, Testcontainers 2.0.5 · Actuator · Docker Compose · GitHub Actions

## Architecture

```mermaid
flowchart LR
  subgraph client ["Client"]
    SWAG["Swagger UI / any HTTP client"]
  end

  subgraph app ["Spring Boot app (per-module packages)"]
    direction TB
    FILTER["JwtAuthenticationFilter<br/>bearer token to principal"]
    SEC["SecurityConfig<br/>role rules per endpoint"]
    CTRL["Controllers<br/>DTOs in, DTOs out"]
    SVC["Services<br/>booking, slot, record, billing, audit rules"]
    ASPECT["RecordAccessAspect<br/>READ and WRITE audit trail"]
    REPO["Spring Data repositories<br/>locks, specifications, pages"]
  end

  DB[("H2 in dev<br/>MySQL in prod<br/>same Flyway migrations")]

  SWAG -->|"HTTPS/JSON"| FILTER --> SEC --> CTRL --> SVC --> REPO --> DB
  SVC -.->|"@AuditedRecordAccess"| ASPECT -.-> REPO
  SVC -.->|"Clock from app.zone-id"| CLOCK["Hospital wall clock<br/>Asia/Kolkata"]
```

Layering is strict: controllers take and return DTOs and never expose an entity; every write path is a service method inside a transaction; only repositories speak SQL. All slot arithmetic uses an injected `Clock` bound to `app.zone-id`, so the hospital's wall clock decides what "today" means and tests can freeze time.

## Data model

```mermaid
erDiagram
  USERS ||--o| PATIENTS : "patient login"
  USERS ||--o| DOCTORS : "doctor login"
  USERS ||--o{ REFRESH_TOKENS : "sessions"
  USERS ||--o{ AUDIT_LOGS : "acted in"
  DOCTORS ||--o{ DOCTOR_SCHEDULES : "works"
  DOCTORS ||--o{ DOCTOR_LEAVES : "takes"
  DOCTORS ||--o{ APPOINTMENTS : "sees"
  PATIENTS ||--o{ APPOINTMENTS : "books"
  APPOINTMENTS ||--o| MEDICAL_RECORDS : "produces"
  APPOINTMENTS ||--o| INVOICES : "bills"
  PATIENTS ||--o{ INVOICES : "owes"
  INVOICES ||--o{ INVOICE_ITEMS : "itemised in"
  BILLABLE_ITEMS ||--o{ INVOICE_ITEMS : "priced as (by code)"

  USERS {
    bigint id PK
    varchar email UK
    varchar password_hash
    varchar role
    boolean enabled
  }
  PATIENTS {
    bigint id PK
    bigint user_id FK "nullable: desk-registered"
    varchar email UK
    varchar name
    date date_of_birth
    varchar blood_group
  }
  DOCTORS {
    bigint id PK
    bigint user_id FK
    varchar registration_number UK
    int consultation_minutes "slot grid size"
    decimal consultation_fee
    boolean enabled
  }
  DOCTOR_SCHEDULES {
    bigint id PK
    bigint doctor_id FK
    varchar day_of_week
    time start_time
    time end_time
  }
  DOCTOR_LEAVES {
    bigint id PK
    bigint doctor_id FK
    date leave_date
    time start_time
    boolean approved
  }
  APPOINTMENTS {
    bigint id PK
    bigint doctor_id FK
    bigint patient_id FK
    datetime slot_start
    datetime slot_end
    varchar status
    varchar active_status "null once terminal"
    int version
  }
  MEDICAL_RECORDS {
    bigint id PK
    bigint appointment_id FK "unique: one per visit"
    bigint doctor_id FK
    varchar diagnosis
    varchar prescription
    int version "optimistic lock"
  }
  INVOICES {
    bigint id PK
    bigint appointment_id FK "unique: one per visit"
    bigint patient_id FK
    varchar invoice_number UK
    varchar status
    decimal total_amount
  }
  INVOICE_ITEMS {
    bigint id PK
    bigint invoice_id FK
    varchar billable_item_code "catalogue snapshot"
    int quantity
    decimal line_amount
  }
  BILLABLE_ITEMS {
    bigint id PK
    varchar code UK
    varchar category
    decimal unit_price
  }
  AUDIT_LOGS {
    bigint id PK
    bigint actor_user_id FK
    varchar action "READ or WRITE"
    varchar resource_type
    varchar resource_id
    varchar source_ip
  }
  REFRESH_TOKENS {
    bigint id PK
    bigint user_id FK
    varchar token_hash "sha-256"
    datetime expires_at
    boolean revoked
  }
```

Two relationships are worth defending. `medical_records.appointment_id` and `invoices.appointment_id` are both `UNIQUE`, which is what makes "one record and one bill per visit" a database rule rather than a service convention. `invoice_items.billable_item_code` stores the catalogue code as text instead of a foreign key on purpose: a bill must keep saying what was charged in 2026 even after the item is renamed or retired.

## Run it

Needs JDK 21+ and Maven 3.9+. No database, no Docker, no environment variables:

```
mvn spring-boot:run
```

Then open <http://localhost:8080/swagger-ui.html>. The app starts on in-memory H2, Flyway applies the migrations, and a dev loader seeds fake data: 8 doctors working 09:00-13:00 plus 14:00-17:00 on most weekdays (one block on Saturday, every other doctor off Sunday), 16 patients, 47 appointments (12 completed, 35 still upcoming), each completed visit carrying a clinical record and an invoice, 8 of those 12 bills already marked paid, and one doctor on leave mid-week. Everything is reset on restart.

Sign in with any of these (all fake, dev profile only, password `Hospital@2026`):

| Account | Role |
| --- | --- |
| `admin@example.com` | Admin |
| `reception@example.com` | Receptionist |
| `doctor1@example.com` … `doctor8@example.com` | Doctor |
| `patient1@example.com` … `patient4@example.com` | Patient |

`GET /actuator/health` is public; everything else needs a bearer token from `POST /auth/login`.

## Verify it

With the app running as above, and Node 18 or newer (the script uses global `fetch` and nothing else):

```
node scripts/verify-api.mjs
```

This drives the live API and prints one line per behaviour — 95 checks on a clean database. It is the fastest way to see the interesting paths, because it asserts them rather than describing them: a race of ten concurrent bookings leaves exactly one appointment; a cancelled slot is bookable again; a patient cannot read another patient's history; a doctor cannot open a record for a patient they have never seen; a replayed refresh token kills the session; a client-supplied invoice price is ignored. It expects the dev seed data and the default port.

## Tests

```
mvn test
```

40 tests run anywhere and cover the slot rules with a frozen clock, the row-level access matrix, JWT accept/reject cases, the status codes the exception advice returns, and the fetch graph the appointment page maps. 6 further tests run the booking constraint and the Flyway migrations against a real MySQL container; they need Docker and skip themselves without it — on a machine with no Docker, `mvn test` reports `Tests run: 46, Failures: 0, Skipped: 6` — which is why CI is the place they actually execute.

## Running on MySQL

```
cp .env.example .env   # then fill in the three values
docker compose up --build
```

Compose starts MySQL 8.4 and the app with `SPRING_PROFILES_ACTIVE=prod`. The prod profile reads `DB_URL`, `DB_USERNAME`, `DB_PASSWORD` and `JWT_SECRET` from the environment and refuses to boot if `JWT_SECRET` is missing or shorter than 32 characters, so a deployment that forgot it fails at startup instead of quietly signing tokens with a throwaway key. The same two migration files are written for both engines, which is why they avoid MySQL-only syntax; applying them to a real MySQL container is what the CI integration tests do. Hibernate only validates the result (`ddl-auto: validate`).

### Without Docker

If MySQL 8 already runs on your machine, provision a schema instead of a container:

```
powershell -NoProfile -ExecutionPolicy Bypass -File scripts\mysql-provision.ps1
scripts\run-mysql.cmd
```

The first command asks for your MySQL admin password through a hidden prompt (it is never echoed or stored), creates the `hms` schema plus an `hms` account granted on `hms.*` only, generates an app password and a JWT secret, and writes them to a git-ignored `.env` next to `pom.xml`. The second loads that `.env` into the environment and starts the app with `SPRING_PROFILES_ACTIVE=prod,dev` — `dev` is there for the seed data, so `scripts/verify-api.mjs` runs against MySQL rather than H2. The loader is a script because Spring Boot does not read `.env` on its own; that is why the compose path and this one are written differently. Both scripts locate the project from their own path, so they work from any directory, and the provisioner refuses to write credentials anywhere without a `pom.xml` beside it.

## If you want to interview me about it

- **Pessimistic for slots, optimistic for records.** A slot is a scarce resource where conflicts are expected and the loser must not waste work, so the booking path locks the row and lets the unique index decide. A medical record edit is long-typed and rarely contested, so `@Version` on `medical_records` costs nothing until two doctors really do collide, and then it is a `409` telling them to reload.
- **JWT here.** Access tokens are short-lived (15 min) and carry only user id, email and role; the principal never carries the patient or doctor row, so a token cannot smuggle a different subject. Refresh tokens are opaque, hashed at rest, rotated on use, and reuse revokes the family.
- **N+1.** `open-in-view: false` forces the problem to surface in tests rather than in production, and it did: the appointment page mapped each row through lazy `doctor` and `patient` associations, so a page cost one extra select per distinct doctor and patient — the persistence context deduplicating, not a fetch strategy. The paged queries now carry an `@EntityGraph` for the to-one associations they map (`doctor`/`patient` on appointments, `appointment`/`patient`/`doctor` on record history, `patient`/`appointment` on invoices), and `AppointmentPageFetchTest` fails if that graph is dropped. Invoice lines are the one association left lazy on purpose: it is a collection, and a fetch join would make Hibernate paginate invoices in memory, so it is batch fetched instead — one extra select per page rather than one per invoice.
- **Why the availability feed and booking share one class.** Two implementations of "is this slot free" always drift, and the drift shows up as patients being offered slots that then fail. One `SlotService` is the only place that decides.
- **Scale it to 100 hospitals.** `hospital_id` on every table plus a tenant filter, or schema-per-tenant with one connection pool per hot tenant. Then cache the availability feed keyed by doctor and date (invalidate on booking), push reads to replicas, move slot generation off the request path, and put an idempotency key on booking so a retried request cannot become two visits.
- **What I would do with more time.** A real front end for the patient portal, Flyway-tested migrations against both engines in CI, and property-based tests for the slot grid.

## Future scope

Deliberately left out to keep the core finishable: pharmacy inventory, laboratory orders and results, insurance claims and pre-authorisation, ward and bed management, teleconsultation links, SMS/WhatsApp reminders, and online payment capture. Of these, lab and pharmacy are the natural next step because they attach to data that already exists here (an appointment and a billable catalogue).

## Data and privacy

No real patient data anywhere. Names, phone numbers, emails, registrations and clinical notes are generated fake values under the `example.com` domain, and the dev password above protects nothing but fake accounts. The prod profile has no seed loader and requires a real `JWT_SECRET`.
