package com.utkarsh.hms.doctor.dto;

import java.math.BigDecimal;
import java.util.List;

public record DoctorResponse(
        Long id,
        String name,
        String specialization,
        String registrationNumber,
        int consultationMinutes,
        BigDecimal consultationFee,
        String roomNumber,
        boolean enabled,
        boolean hasLogin,
        List<ScheduleResponse> schedules) {
}
