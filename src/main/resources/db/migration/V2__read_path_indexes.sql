-- Read-path indexes. The search screen filters on name/phone/email, the day
-- sheet queries one doctor's appointments for one date, and the audit trail is
-- paged by resource.

CREATE INDEX idx_patients_name ON patients (name);
CREATE INDEX idx_patients_phone ON patients (phone);

CREATE INDEX idx_appointments_doctor_start ON appointments (doctor_id, slot_start);
CREATE INDEX idx_appointments_patient_start ON appointments (patient_id, slot_start);
CREATE INDEX idx_appointments_status ON appointments (status);

CREATE INDEX idx_records_patient ON medical_records (patient_id, created_at);
CREATE INDEX idx_records_doctor ON medical_records (doctor_id);

CREATE INDEX idx_invoices_patient_status ON invoices (patient_id, status);

CREATE INDEX idx_audit_resource_time ON audit_logs (resource_type, resource_id, occurred_at);
CREATE INDEX idx_audit_actor_time ON audit_logs (actor_user_id, occurred_at);

CREATE INDEX idx_leaves_doctor_date ON doctor_leaves (doctor_id, leave_date);

CREATE INDEX idx_refresh_user ON refresh_tokens (user_id, revoked);
