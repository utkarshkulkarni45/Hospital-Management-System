package com.utkarsh.hms.admin.controller;

import com.utkarsh.hms.admin.dto.CreateBillableItemRequest;
import com.utkarsh.hms.admin.dto.CreateDoctorRequest;
import com.utkarsh.hms.admin.dto.CreateStaffRequest;
import com.utkarsh.hms.admin.service.AdminService;
import com.utkarsh.hms.auth.dto.UserResponse;
import com.utkarsh.hms.billing.dto.BillableItemResponse;
import com.utkarsh.hms.common.PageResponse;
import com.utkarsh.hms.common.Role;
import com.utkarsh.hms.doctor.dto.DoctorResponse;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * Every route here is already restricted to administrators by the filter chain
 * ({@code /admin/**}), so no per-method annotations are needed.
 */
@RestController
@RequestMapping("/admin")
public class AdminController {

    private final AdminService adminService;

    public AdminController(AdminService adminService) {
        this.adminService = adminService;
    }

    @PostMapping("/doctors")
    public ResponseEntity<DoctorResponse> createDoctor(@Valid @RequestBody CreateDoctorRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(adminService.createDoctor(request));
    }

    @PostMapping("/receptionists")
    public ResponseEntity<UserResponse> createReceptionist(@Valid @RequestBody CreateStaffRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(adminService.createReceptionist(request));
    }

    @GetMapping("/users")
    public PageResponse<UserResponse> listUsers(
            @RequestParam(required = false) Role role,
            @PageableDefault(size = 20, sort = "email", direction = Sort.Direction.ASC) Pageable pageable) {
        return adminService.listUsers(role, pageable);
    }

    @PutMapping("/users/{id}/status")
    public UserResponse setStatus(@PathVariable Long id, @RequestParam boolean enabled) {
        return adminService.setUserEnabled(id, enabled);
    }

    @PutMapping("/users/{id}/password")
    public UserResponse resetPassword(@PathVariable Long id,
                                      @RequestParam @NotBlank(message = "password is required") String password) {
        return adminService.resetPassword(id, password);
    }

    @PostMapping("/billable-items")
    public ResponseEntity<BillableItemResponse> addBillableItem(
            @Valid @RequestBody CreateBillableItemRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(adminService.addBillableItem(request));
    }
}
