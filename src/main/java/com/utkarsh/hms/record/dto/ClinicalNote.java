package com.utkarsh.hms.record.dto;

import java.time.LocalDate;

/** The clinical fields a doctor writes, shared by the create and the edit payload. */
public interface ClinicalNote {

    String vitals();

    String diagnosis();

    String notes();

    String prescription();

    LocalDate followUpDate();
}
