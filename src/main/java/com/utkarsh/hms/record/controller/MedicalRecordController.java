package com.utkarsh.hms.record.controller;

import com.utkarsh.hms.auth.security.AccessControl;
import com.utkarsh.hms.common.PageResponse;
import com.utkarsh.hms.record.dto.CreateRecordRequest;
import com.utkarsh.hms.record.dto.MedicalRecordResponse;
import com.utkarsh.hms.record.dto.UpdateRecordRequest;
import com.utkarsh.hms.record.service.MedicalRecordService;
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

@RestController
@RequestMapping("/api/records")
public class MedicalRecordController {

    private final MedicalRecordService recordService;
    private final AccessControl accessControl;

    public MedicalRecordController(MedicalRecordService recordService, AccessControl accessControl) {
        this.recordService = recordService;
        this.accessControl = accessControl;
    }

    @PostMapping
    @PreAuthorize("hasRole('DOCTOR')")
    public ResponseEntity<MedicalRecordResponse> create(@Valid @RequestBody CreateRecordRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(recordService.create(request));
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasRole('DOCTOR')")
    public MedicalRecordResponse update(@PathVariable Long id, @Valid @RequestBody UpdateRecordRequest request) {
        return recordService.update(id, request);
    }

    @GetMapping("/{id}")
    public MedicalRecordResponse detail(@PathVariable Long id) {
        return recordService.detail(id);
    }

    @GetMapping("/patients/{patientId}")
    public PageResponse<MedicalRecordResponse> history(
            @PathVariable Long patientId,
            @RequestParam(required = false) LocalDate since,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return recordService.history(patientId, since, pageable);
    }

    /** Resolves the subject from the token, so a patient cannot ask for someone else's file. */
    @GetMapping("/me/history")
    @PreAuthorize("hasRole('PATIENT')")
    public PageResponse<MedicalRecordResponse> myHistory(
            @RequestParam(required = false) LocalDate since,
            @PageableDefault(size = 20, sort = "createdAt", direction = Sort.Direction.DESC) Pageable pageable) {
        return recordService.history(accessControl.currentPatient().getId(), since, pageable);
    }
}
