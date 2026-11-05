package com.utkarsh.hms.doctor.repository;

import com.utkarsh.hms.doctor.entity.DoctorSchedule;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.DayOfWeek;
import java.util.List;

public interface DoctorScheduleRepository extends JpaRepository<DoctorSchedule, Long> {

    List<DoctorSchedule> findByDoctorIdOrderByDayOfWeekAscStartTimeAsc(Long doctorId);

    List<DoctorSchedule> findByDoctorIdAndDayOfWeek(Long doctorId, DayOfWeek dayOfWeek);

    void deleteByDoctorIdAndDayOfWeekAndStartTimeAndEndTime(Long doctorId, DayOfWeek dayOfWeek,
                                                            java.time.LocalTime startTime,
                                                            java.time.LocalTime endTime);
}
