package com.utkarsh.hms.auth.controller;

import com.utkarsh.hms.auth.dto.AuthResponse;
import com.utkarsh.hms.auth.dto.LoginRequest;
import com.utkarsh.hms.auth.dto.RefreshRequest;
import com.utkarsh.hms.auth.dto.RegisterRequest;
import com.utkarsh.hms.auth.dto.UserResponse;
import com.utkarsh.hms.auth.security.AccessControl;
import com.utkarsh.hms.auth.service.AuthService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/auth")
public class AuthController {

    private final AuthService authService;
    private final AccessControl accessControl;

    public AuthController(AuthService authService, AccessControl accessControl) {
        this.authService = authService;
        this.accessControl = accessControl;
    }

    @PostMapping("/register")
    public ResponseEntity<AuthResponse> register(@Valid @RequestBody RegisterRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED).body(authService.register(request));
    }

    @PostMapping("/login")
    public AuthResponse login(@Valid @RequestBody LoginRequest request) {
        return authService.login(request);
    }

    @PostMapping("/refresh")
    public AuthResponse refresh(@Valid @RequestBody RefreshRequest request) {
        return authService.refresh(request);
    }

    @PostMapping("/logout")
    public ResponseEntity<Void> logout(@Valid @RequestBody RefreshRequest request) {
        authService.logout(request);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/me")
    public UserResponse me() {
        return authService.currentUser(accessControl.currentPrincipal());
    }
}
