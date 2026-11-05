package com.utkarsh.hms.admin.service;

import com.utkarsh.hms.admin.dto.CreateBillableItemRequest;
import com.utkarsh.hms.admin.dto.CreateDoctorRequest;
import com.utkarsh.hms.admin.dto.CreateStaffRequest;
import com.utkarsh.hms.audit.AuditService;
import com.utkarsh.hms.auth.dto.UserResponse;
import com.utkarsh.hms.auth.entity.User;
import com.utkarsh.hms.auth.repository.RefreshTokenRepository;
import com.utkarsh.hms.auth.repository.UserRepository;
import com.utkarsh.hms.common.PageResponse;
import com.utkarsh.hms.common.Role;
import com.utkarsh.hms.common.exception.ApiRequestException;
import com.utkarsh.hms.doctor.dto.DoctorResponse;
import com.utkarsh.hms.doctor.service.DoctorService;
import com.utkarsh.hms.billing.dto.BillableItemResponse;
import com.utkarsh.hms.billing.entity.BillableItem;
import com.utkarsh.hms.billing.repository.BillableItemRepository;
import org.springframework.data.domain.Pageable;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.LocalDateTime;

/**
 * Staff provisioning. Creating a doctor is two rows in one transaction: the
 * account and the clinical profile, because a profile nobody can log into is a
 * defect, not a staging step.
 */
@Service
public class AdminService {

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final BillableItemRepository billableItemRepository;
    private final DoctorService doctorService;
    private final PasswordEncoder passwordEncoder;
    private final AuditService auditService;
    private final Clock clock;

    public AdminService(UserRepository userRepository,
                        RefreshTokenRepository refreshTokenRepository,
                        BillableItemRepository billableItemRepository,
                        DoctorService doctorService,
                        PasswordEncoder passwordEncoder,
                        AuditService auditService,
                        Clock clock) {
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.billableItemRepository = billableItemRepository;
        this.doctorService = doctorService;
        this.passwordEncoder = passwordEncoder;
        this.auditService = auditService;
        this.clock = clock;
    }

    @Transactional
    public DoctorResponse createDoctor(CreateDoctorRequest request) {
        User user = newUser(request.email(), request.password(), request.profile().name(), Role.DOCTOR);
        return doctorService.create(request.profile(), user);
    }

    @Transactional
    public UserResponse createReceptionist(CreateStaffRequest request) {
        return toResponse(newUser(request.email(), request.password(), request.fullName(), Role.RECEPTIONIST));
    }

    @Transactional
    public UserResponse setUserEnabled(Long userId, boolean enabled) {
        User user = userRepository.findById(userId)
                .orElseThrow(() -> ApiRequestException.notFound("User " + userId + " not found"));
        if (user.getRole() == Role.ADMIN && !enabled) {
            throw ApiRequestException.badRequest("The last administrator cannot be locked out this way");
        }
        user.setEnabled(enabled);
        if (!enabled) {
            // Disabling must also end live sessions, or the old refresh token keeps
            // working until it expires.
            refreshTokenRepository.deleteByUserId(user.getId());
            auditService.record("WRITE", "USER", String.valueOf(user.getId()), "Account disabled, sessions revoked");
        }
        return toResponse(userRepository.save(user));
    }

    @Transactional
    public UserResponse resetPassword(Long userId, String newPassword) {
        if (newPassword == null || newPassword.length() < 10 || newPassword.length() > 64) {
            throw ApiRequestException.badRequest("password must be between 10 and 64 characters");
        }
        User user = userRepository.findById(userId)
                .orElseThrow(() -> ApiRequestException.notFound("User " + userId + " not found"));
        user.setPasswordHash(passwordEncoder.encode(newPassword));
        refreshTokenRepository.deleteByUserId(user.getId());
        auditService.record("WRITE", "USER", String.valueOf(user.getId()), "Password reset by an administrator");
        return toResponse(userRepository.save(user));
    }

    @Transactional(readOnly = true)
    public PageResponse<UserResponse> listUsers(Role role, Pageable pageable) {
        return PageResponse.of(
                role == null
                        ? userRepository.findAll(pageable)
                        : userRepository.findByRole(role, pageable),
                AdminService::toResponse);
    }

    @Transactional
    public BillableItemResponse addBillableItem(CreateBillableItemRequest request) {
        if (billableItemRepository.findByCode(request.code()).isPresent()) {
            throw ApiRequestException.conflict("A billable item with code " + request.code() + " already exists");
        }
        BillableItem saved = billableItemRepository.save(new BillableItem(request.code(), request.name(),
                request.category(), request.unitPrice()));
        return new BillableItemResponse(saved.getCode(), saved.getName(), saved.getCategory(),
                saved.getUnitPrice());
    }

    private User newUser(String email, String password, String fullName, Role role) {
        String normalised = email.toLowerCase().trim();
        if (userRepository.existsByEmailIgnoreCase(normalised)) {
            throw ApiRequestException.conflict("An account with that email already exists");
        }
        User user = new User(normalised, passwordEncoder.encode(password), fullName, role);
        user.setCreatedAt(LocalDateTime.now(clock));
        return userRepository.save(user);
    }

    private static UserResponse toResponse(User user) {
        return new UserResponse(user.getId(), user.getEmail(), user.getFullName(), user.getRole());
    }
}
