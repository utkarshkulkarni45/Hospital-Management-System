package com.utkarsh.hms.patient.controller;

import com.utkarsh.hms.common.PageResponse;
import com.utkarsh.hms.patient.dto.PatientRequest;
import com.utkarsh.hms.patient.dto.PatientResponse;
import com.utkarsh.hms.patient.dto.UpdateContactRequest;
import com.utkarsh.hms.patient.entity.Gender;
import com.utkarsh.hms.patient.service.PatientService;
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

@RestController
@RequestMapping("/api/patients")
public class PatientController {

    private final PatientService patientService;

    public PatientController(PatientService patientService) {
        this.patientService = patientService;
    }

    @PostMapping
    @PreAuthorize("hasAnyRole('RECEPTIONIST', 'ADMIN')")
    public ResponseEntity<PatientResponse> create(@Valid @RequestBody PatientRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(patientService.create(request));
    }

    @GetMapping
    public PageResponse<PatientResponse> search(
            @RequestParam(required = false) String term,
            @RequestParam(required = false) Gender gender,
            @RequestParam(required = false) String bloodGroup,
            @RequestParam(required = false) Long doctorId,
            @PageableDefault(size = 20, sort = "name", direction = Sort.Direction.ASC) Pageable pageable) {
        return patientService.search(term, gender, bloodGroup, doctorId, pageable);
    }

    @GetMapping("/me")
    @PreAuthorize("hasRole('PATIENT')")
    public PatientResponse me() {
        return patientService.me();
    }

    @GetMapping("/{id}")
    public PatientResponse detail(@PathVariable Long id) {
        return patientService.detail(id);
    }

    @PutMapping("/{id}")
    @PreAuthorize("hasAnyRole('RECEPTIONIST', 'ADMIN')")
    public PatientResponse update(@PathVariable Long id, @Valid @RequestBody PatientRequest request) {
        return patientService.update(id, request);
    }

    @PutMapping("/{id}/contact")
    public PatientResponse updateContact(@PathVariable Long id, @Valid @RequestBody UpdateContactRequest request) {
        return patientService.updateContact(id, request);
    }
}
