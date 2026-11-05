package com.utkarsh.hms.audit.dto;

import java.time.LocalDateTime;

public record AuditLogResponse(
        Long id,
        Long actorUserId,
        String actorRole,
        String action,
        String resourceType,
        String resourceId,
        String details,
        String sourceIp,
        LocalDateTime occurredAt) {
}
