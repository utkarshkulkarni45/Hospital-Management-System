package com.utkarsh.hms.doctor.dto;

import java.time.DayOfWeek;
import java.time.LocalTime;

public record ScheduleResponse(Long id, DayOfWeek dayOfWeek, LocalTime startTime, LocalTime endTime) {
}
