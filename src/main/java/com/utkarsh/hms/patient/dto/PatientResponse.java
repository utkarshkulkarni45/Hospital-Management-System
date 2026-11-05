package com.utkarsh.hms.patient.dto;

import com.utkarsh.hms.patient.entity.Gender;

import java.time.LocalDate;
import java.time.LocalDateTime;

public record PatientResponse(
        Long id,
        String name,
        LocalDate dateOfBirth,
        int ageYears,
        Gender gender,
        String phone,
        String email,
        String bloodGroup,
        String address,
        String allergies,
        boolean hasLogin,
        LocalDateTime createdAt) {
}
