package com.utkarsh.hms.doctor.repository;

import com.utkarsh.hms.doctor.entity.DoctorLeave;
import org.springframework.data.jpa.repository.JpaRepository;

import java.time.LocalDate;
import java.util.List;

public interface DoctorLeaveRepository extends JpaRepository<DoctorLeave, Long> {

    List<DoctorLeave> findByDoctorIdAndLeaveDateAndApprovedTrue(Long doctorId, LocalDate leaveDate);

    List<DoctorLeave> findByDoctorIdAndLeaveDateBetweenOrderByLeaveDateAsc(Long doctorId,
                                                                          LocalDate from,
                                                                          LocalDate to);

    boolean existsByDoctorIdAndLeaveDateAndStartTimeAndEndTime(Long doctorId, LocalDate leaveDate,
                                                               java.time.LocalTime startTime,
                                                               java.time.LocalTime endTime);
}
