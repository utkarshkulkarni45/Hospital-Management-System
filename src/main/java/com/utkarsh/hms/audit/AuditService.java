package com.utkarsh.hms.audit;

import com.utkarsh.hms.audit.entity.AuditLog;
import com.utkarsh.hms.audit.repository.AuditLogRepository;
import com.utkarsh.hms.auth.security.AuthPrincipal;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

import java.time.Clock;
import java.time.LocalDateTime;

/**
 * The only place an audit row is written. Uses its own transaction so a rollback
 * in the caller cannot erase the evidence that the access happened.
 */
@Service
public class AuditService {

    private static final Logger log = LoggerFactory.getLogger(AuditService.class);
    private static final int DETAILS_LIMIT = 500;

    private final AuditLogRepository auditLogRepository;
    private final Clock clock;

    public AuditService(AuditLogRepository auditLogRepository, Clock clock) {
        this.auditLogRepository = auditLogRepository;
        this.clock = clock;
    }

    @Transactional(propagation = Propagation.REQUIRES_NEW)
    public void record(String action, String resourceType, String resourceId, String details) {
        AuthPrincipal principal = currentPrincipal();
        try {
            auditLogRepository.save(new AuditLog(
                    principal == null ? null : principal.userId(),
                    principal == null ? "ANONYMOUS" : principal.role().name(),
                    action,
                    resourceType,
                    resourceId,
                    truncate(details),
                    clientIp(),
                    LocalDateTime.now(clock)));
        } catch (RuntimeException ex) {
            // Audit failure must never take down a clinical read.
            log.error("Could not write audit row for {} {} {}", action, resourceType, resourceId, ex);
        }
    }

    @Transactional(readOnly = true)
    public Page<AuditLog> byResource(String resourceType, String resourceId, Pageable pageable) {
        return auditLogRepository.findByResourceTypeAndResourceIdOrderByOccurredAtDesc(
                resourceType, resourceId, pageable);
    }

    @Transactional(readOnly = true)
    public Page<AuditLog> byActor(Long actorUserId, Pageable pageable) {
        return auditLogRepository.findByActorUserIdOrderByOccurredAtDesc(actorUserId, pageable);
    }

    private static AuthPrincipal currentPrincipal() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication != null && authentication.getPrincipal() instanceof AuthPrincipal principal) {
            return principal;
        }
        return null;
    }

    private static String clientIp() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            HttpServletRequest request = attributes.getRequest();
            String forwarded = request.getHeader("X-Forwarded-For");
            if (forwarded != null && !forwarded.isBlank()) {
                return forwarded.split(",")[0].trim();
            }
            return request.getRemoteAddr();
        }
        return "non-http";
    }

    private static String truncate(String details) {
        if (details == null) {
            return null;
        }
        return details.length() <= DETAILS_LIMIT ? details : details.substring(0, DETAILS_LIMIT);
    }
}
