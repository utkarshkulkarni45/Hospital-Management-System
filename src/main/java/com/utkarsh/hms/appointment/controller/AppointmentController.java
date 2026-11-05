package com.utkarsh.hms.appointment.controller;

import com.utkarsh.hms.appointment.dto.AppointmentResponse;
import com.utkarsh.hms.appointment.dto.BookAppointmentRequest;
import com.utkarsh.hms.appointment.dto.CancelRequest;
import com.utkarsh.hms.appointment.dto.RescheduleRequest;
import com.utkarsh.hms.appointment.dto.SlotDto;
import com.utkarsh.hms.appointment.entity.AppointmentStatus;
import com.utkarsh.hms.appointment.service.AppointmentService;
import com.utkarsh.hms.appointment.service.AvailabilityService;
import com.utkarsh.hms.common.PageResponse;
import jakarta.validation.Valid;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.prepost.PreAuthorize;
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
@RequestMapping("/api/appointments")
public class AppointmentController {

    private final AppointmentService appointmentService;
    private final AvailabilityService availabilityService;

    public AppointmentController(AppointmentService appointmentService,
                                 AvailabilityService availabilityService) {
        this.appointmentService = appointmentService;
        this.availabilityService = availabilityService;
    }

    @GetMapping("/availability")
    public List<SlotDto> availability(@RequestParam long doctorId, @RequestParam LocalDate date) {
        return availabilityService.slotsOn(doctorId, date);
    }

    @GetMapping("/day-sheet")
    @PreAuthorize("hasAnyRole('DOCTOR', 'RECEPTIONIST', 'ADMIN')")
    public List<AppointmentResponse> daySheet(@RequestParam long doctorId, @RequestParam LocalDate date) {
        return appointmentService.daySheet(doctorId, date);
    }

    @GetMapping
    public PageResponse<AppointmentResponse> search(
            @RequestParam(required = false) Long patientId,
            @RequestParam(required = false) Long doctorId,
            @RequestParam(required = false) AppointmentStatus status,
            @RequestParam(required = false) LocalDate from,
            @RequestParam(required = false) LocalDate to,
            @PageableDefault(size = 20, sort = "slotStart", direction = Sort.Direction.ASC) Pageable pageable) {
        return appointmentService.search(patientId, doctorId, status, from, to, pageable);
    }

    @GetMapping("/{id}")
    public AppointmentResponse detail(@PathVariable Long id) {
        return appointmentService.detail(id);
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('PATIENT', 'RECEPTIONIST', 'ADMIN')")
    public ResponseEntity<AppointmentResponse> book(@Valid @RequestBody BookAppointmentRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(appointmentService.book(request));
    }

    @PutMapping("/{id}/reschedule")
    public AppointmentResponse reschedule(@PathVariable Long id, @Valid @RequestBody RescheduleRequest request) {
        return appointmentService.reschedule(id, request);
    }

    @PutMapping("/{id}/cancel")
    public AppointmentResponse cancel(@PathVariable Long id, @Valid @RequestBody CancelRequest request) {
        return appointmentService.cancel(id, request);
    }

    @PutMapping("/{id}/complete")
    @PreAuthorize("hasAnyRole('DOCTOR', 'RECEPTIONIST', 'ADMIN')")
    public AppointmentResponse complete(@PathVariable Long id) {
        return appointmentService.complete(id);
    }

    @PutMapping("/{id}/no-show")
    @PreAuthorize("hasAnyRole('DOCTOR', 'RECEPTIONIST', 'ADMIN')")
    public AppointmentResponse noShow(@PathVariable Long id) {
        return appointmentService.markNoShow(id);
    }
}
