package com.utkarsh.hms.auth.dto;

import com.utkarsh.hms.common.Role;

public record UserResponse(Long id, String email, String fullName, Role role) {
}
