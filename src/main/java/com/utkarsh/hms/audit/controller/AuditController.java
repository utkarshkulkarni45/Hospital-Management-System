package com.utkarsh.hms.audit.controller;

import com.utkarsh.hms.audit.AuditService;
import com.utkarsh.hms.audit.dto.AuditLogResponse;
import com.utkarsh.hms.common.PageResponse;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.web.PageableDefault;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * The audit trail is readable by administrators only, and it is deliberately the
 * one thing an admin gets in place of clinical text.
 */
@RestController
@RequestMapping("/api/audit")
@PreAuthorize("hasRole('ADMIN')")
public class AuditController {

    private final AuditService auditService;

    public AuditController(AuditService auditService) {
        this.auditService = auditService;
    }

    @GetMapping("/records/{recordId}")
    public PageResponse<AuditLogResponse> recordAccess(@PathVariable Long recordId,
                                  @PageableDefault(size = 50, sort = "occurredAt",
                                          direction = Sort.Direction.DESC) Pageable pageable) {
        return PageResponse.of(auditService.byResource("MEDICAL_RECORD", String.valueOf(recordId), pageable),
                AuditController::toResponse);
    }

    @GetMapping("/users/{userId}")
    public PageResponse<AuditLogResponse> actor(@PathVariable Long userId,
                               @PageableDefault(size = 50, sort = "occurredAt",
                                       direction = Sort.Direction.DESC) Pageable pageable) {
        return PageResponse.of(auditService.byActor(userId, pageable), AuditController::toResponse);
    }

    private static AuditLogResponse toResponse(com.utkarsh.hms.audit.entity.AuditLog log) {
        return new AuditLogResponse(log.getId(), log.getActorUserId(), log.getActorRole(), log.getAction(),
                log.getResourceType(), log.getResourceId(), log.getDetails(), log.getSourceIp(),
                log.getOccurredAt());
    }
}
