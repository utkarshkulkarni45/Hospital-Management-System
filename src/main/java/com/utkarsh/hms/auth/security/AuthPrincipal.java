package com.utkarsh.hms.auth.security;

import com.utkarsh.hms.common.Role;

/**
 * The authenticated caller. Deliberately holds only identity, never the patient
 * or doctor row: those are resolved through the database on demand so a token
 * cannot smuggle a different subject.
 */
public record AuthPrincipal(Long userId, String email, Role role) {

    public boolean hasRole(Role candidate) {
        return role == candidate;
    }
}
