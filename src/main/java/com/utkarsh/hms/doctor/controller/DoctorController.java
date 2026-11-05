package com.utkarsh.hms.doctor.controller;

import com.utkarsh.hms.auth.security.AccessControl;
import com.utkarsh.hms.common.PageResponse;
import com.utkarsh.hms.doctor.dto.DoctorRequest;
import com.utkarsh.hms.doctor.dto.DoctorResponse;
import com.utkarsh.hms.doctor.dto.LeaveRequest;
import com.utkarsh.hms.doctor.dto.LeaveResponse;
import com.utkarsh.hms.doctor.dto.ScheduleRequest;
import com.utkarsh.hms.doctor.service.DoctorService;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.time.LocalDate;
import java.util.List;

@RestController
@RequestMapping("/api/doctors")
public class DoctorController {

    private final DoctorService doctorService;
    private final AccessControl accessControl;

    public DoctorController(DoctorService doctorService, AccessControl accessControl) {
        this.doctorService = doctorService;
        this.accessControl = accessControl;
    }

    @GetMapping
    public PageResponse<DoctorResponse> search(
            @RequestParam(required = false) String term,
            @RequestParam(required = false) String specialization,
            @PageableDefault(size = 20, sort = "name", direction = Sort.Direction.ASC) Pageable pageable) {
        return doctorService.search(term, specialization, pageable);
    }

    /** Resolved from the token so a doctor never has to know their own id. */
    @GetMapping("/me")
    @PreAuthorize("hasRole('DOCTOR')")
    public DoctorResponse me() {
        return doctorService.detail(accessControl.currentDoctor().getId());
    }

    @GetMapping("/{id}")
    public DoctorResponse detail(@PathVariable Long id) {
        return doctorService.detail(id);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public DoctorResponse update(@PathVariable Long id, @Valid @RequestBody DoctorRequest request) {
        return doctorService.update(id, request);
    }

    @PostMapping("/{id}/schedules")
    @PreAuthorize("hasAnyRole('DOCTOR', 'ADMIN')")
    public DoctorResponse addSchedule(@PathVariable Long id, @Valid @RequestBody ScheduleRequest request) {
        return doctorService.addSchedule(id, request);
    }

    @DeleteMapping("/{id}/schedules/{scheduleId}")
    @PreAuthorize("hasAnyRole('DOCTOR', 'ADMIN')")
    public DoctorResponse removeSchedule(@PathVariable Long id, @PathVariable Long scheduleId) {
        return doctorService.removeSchedule(id, scheduleId);
    }

    @GetMapping("/{id}/leaves")
    @PreAuthorize("hasAnyRole('DOCTOR', 'RECEPTIONIST', 'ADMIN')")
    public List<LeaveResponse> leaves(@PathVariable Long id,
                                      @RequestParam(required = false) LocalDate from,
                                      @RequestParam(required = false) LocalDate to) {
        return doctorService.leaves(id, from, to);
    }

    @PostMapping("/{id}/leaves")
    @PreAuthorize("hasAnyRole('DOCTOR', 'ADMIN')")
    public LeaveResponse addLeave(@PathVariable Long id, @Valid @RequestBody LeaveRequest request) {
        return doctorService.addLeave(id, request);
    }

    @DeleteMapping("/{id}/leaves/{leaveId}")
    @PreAuthorize("hasAnyRole('DOCTOR', 'ADMIN')")
    public void cancelLeave(@PathVariable Long id, @PathVariable Long leaveId) {
        doctorService.cancelLeave(id, leaveId);
    }

    @PutMapping("/{id}/status")
    @PreAuthorize("hasRole('ADMIN')")
    public DoctorResponse setEnabled(@PathVariable Long id, @RequestParam boolean enabled) {
        return doctorService.setEnabled(id, enabled);
    }
}
