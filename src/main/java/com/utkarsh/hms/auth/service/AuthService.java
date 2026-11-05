package com.utkarsh.hms.auth.service;

import com.utkarsh.hms.audit.AuditService;
import com.utkarsh.hms.auth.dto.AuthResponse;
import com.utkarsh.hms.auth.dto.LoginRequest;
import com.utkarsh.hms.auth.dto.RefreshRequest;
import com.utkarsh.hms.auth.dto.RegisterRequest;
import com.utkarsh.hms.auth.dto.UserResponse;
import com.utkarsh.hms.auth.entity.RefreshToken;
import com.utkarsh.hms.auth.entity.User;
import com.utkarsh.hms.auth.repository.RefreshTokenRepository;
import com.utkarsh.hms.auth.repository.UserRepository;
import com.utkarsh.hms.auth.security.AuthPrincipal;
import com.utkarsh.hms.auth.security.JwtService;
import com.utkarsh.hms.common.Role;
import com.utkarsh.hms.common.exception.ApiRequestException;
import com.utkarsh.hms.config.AppProperties;
import com.utkarsh.hms.patient.service.PatientService;
import org.springframework.security.crypto.password.PasswordEncoder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.NoSuchAlgorithmException;
import java.security.SecureRandom;
import java.time.Clock;
import java.time.LocalDateTime;
import java.util.Base64;
import java.util.HexFormat;

/**
 * Short-lived access tokens plus rotating refresh tokens. The password check and
 * the token issue happen in one transaction, and every login or token replay is
 * written to the audit trail.
 */
@Service
public class AuthService {

    private static final int REFRESH_TOKEN_BYTES = 32;

    private final UserRepository userRepository;
    private final RefreshTokenRepository refreshTokenRepository;
    private final PatientService patientService;
    private final PasswordEncoder passwordEncoder;
    private final JwtService jwtService;
    private final AppProperties properties;
    private final AuditService auditService;
    private final SecureRandom random = new SecureRandom();
    private final Clock clock;

    public AuthService(UserRepository userRepository,
                       RefreshTokenRepository refreshTokenRepository,
                       PatientService patientService,
                       PasswordEncoder passwordEncoder,
                       JwtService jwtService,
                       AppProperties properties,
                       AuditService auditService,
                       Clock clock) {
        this.userRepository = userRepository;
        this.refreshTokenRepository = refreshTokenRepository;
        this.patientService = patientService;
        this.passwordEncoder = passwordEncoder;
        this.jwtService = jwtService;
        this.properties = properties;
        this.auditService = auditService;
        this.clock = clock;
    }

    /** Creates the patient login and profile together, then signs the caller in. */
    @Transactional
    public AuthResponse register(RegisterRequest request) {
        if (!request.email().equalsIgnoreCase(request.profile().email())) {
            throw ApiRequestException.badRequest("The profile email must match the account email");
        }
        if (userRepository.existsByEmailIgnoreCase(request.email())) {
            throw ApiRequestException.conflict("An account with that email already exists");
        }
        User user = new User(request.email().toLowerCase(), passwordEncoder.encode(request.password()),
                request.profile().name(), Role.PATIENT);
        user.setCreatedAt(LocalDateTime.now(clock));
        User savedUser = userRepository.save(user);
        patientService.registerFor(savedUser, request.profile());

        savedUser = markLogin(savedUser);
        auditService.record("WRITE", "USER", String.valueOf(savedUser.getId()), "Patient self-registered");
        return issue(savedUser);
    }

    @Transactional
    public AuthResponse login(LoginRequest request) {
        User user = userRepository.findByEmailIgnoreCase(request.email())
                .orElseThrow(() -> ApiRequestException.of(401, "Email or password is incorrect"));
        // One message for both failures, so the endpoint cannot be used to discover
        // which email addresses are registered.
        if (!passwordEncoder.matches(request.password(), user.getPasswordHash())) {
            throw ApiRequestException.of(401, "Email or password is incorrect");
        }
        if (!user.isEnabled()) {
            throw ApiRequestException.forbidden("This account has been disabled");
        }
        user = markLogin(user);
        auditService.record("READ", "USER", String.valueOf(user.getId()), "Login");
        return issue(user);
    }

    @Transactional
    public AuthResponse refresh(RefreshRequest request) {
        String tokenHash = hash(request.refreshToken());
        RefreshToken stored = refreshTokenRepository.findByTokenHash(tokenHash)
                .orElseThrow(() -> ApiRequestException.of(401, "Refresh token is not recognised"));
        User user = stored.getUser();
        if (stored.isRevoked()) {
            // Presenting an already-rotated token means it leaked: drop every live
            // session for that user. The revocation commits in its own transaction,
            // because the 401 below would otherwise roll it back.
            refreshTokenRepository.revokeLiveSessions(user.getId(), LocalDateTime.now(clock));
            auditService.record("WRITE", "USER", String.valueOf(user.getId()),
                    "Refresh token replay detected, all sessions revoked");
            throw ApiRequestException.of(401, "Refresh token was already used, please sign in again");
        }
        if (stored.getExpiresAt().isBefore(LocalDateTime.now(clock))) {
            throw ApiRequestException.of(401, "Session expired, please sign in again");
        }
        stored.setRevoked(true);
        refreshTokenRepository.save(stored);
        return issue(user);
    }

    @Transactional
    public void logout(RefreshRequest request) {
        refreshTokenRepository.findByTokenHash(hash(request.refreshToken())).ifPresent(token -> {
            token.setRevoked(true);
            refreshTokenRepository.save(token);
        });
    }

    @Transactional(readOnly = true)
    public UserResponse currentUser(AuthPrincipal principal) {
        User user = userRepository.findById(principal.userId())
                .orElseThrow(() -> ApiRequestException.of(401, "Session is no longer valid"));
        return toResponse(user);
    }

    private User markLogin(User user) {
        user.setLastLoginAt(LocalDateTime.now(clock));
        return userRepository.save(user);
    }

    private AuthResponse issue(User user) {
        AuthPrincipal principal = new AuthPrincipal(user.getId(), user.getEmail(), user.getRole());
        String access = jwtService.issueAccessToken(principal);
        String rawRefresh = newRefreshToken(random);
        refreshTokenRepository.save(new RefreshToken(user, hash(rawRefresh),
                LocalDateTime.now(clock).plusDays(properties.jwt().refreshTokenDays()),
                LocalDateTime.now(clock)));
        return AuthResponse.bearer(access, jwtService.accessExpiresInSeconds(), rawRefresh, toResponse(user));
    }

    private static UserResponse toResponse(User user) {
        return new UserResponse(user.getId(), user.getEmail(), user.getFullName(), user.getRole());
    }

    private static String hash(String token) {
        try {
            MessageDigest digest = MessageDigest.getInstance("SHA-256");
            return HexFormat.of().formatHex(digest.digest(token.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException ex) {
            throw new IllegalStateException("SHA-256 is required to store refresh tokens", ex);
        }
    }

    /** Opaque, URL-safe and never stored in the clear. */
    private static String newRefreshToken(SecureRandom random) {
        byte[] bytes = new byte[REFRESH_TOKEN_BYTES];
        random.nextBytes(bytes);
        return Base64.getUrlEncoder().withoutPadding().encodeToString(bytes);
    }
}
