package com.utkarsh.hms.audit.entity;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.Getter;
import lombok.NoArgsConstructor;
import lombok.Setter;

import java.time.LocalDateTime;

@Entity
@Table(name = "audit_logs")
@Getter
@Setter
@NoArgsConstructor
public class AuditLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "actor_user_id")
    private Long actorUserId;

    @Column(name = "actor_role", length = 20)
    private String actorRole;

    /** READ or WRITE. */
    @Column(nullable = false, length = 10)
    private String action;

    @Column(name = "resource_type", nullable = false, length = 40)
    private String resourceType;

    /**
     * Kept as text so one column can hold a record id, a patient id or a
     * composite key such as {@code doctor:3/2026-11-05}.
     */
    @Column(name = "resource_id", nullable = false, length = 40)
    private String resourceId;

    @Column(length = 500)
    private String details;

    @Column(name = "source_ip", length = 45)
    private String sourceIp;

    @Column(name = "occurred_at", nullable = false)
    private LocalDateTime occurredAt;

    public AuditLog(Long actorUserId, String actorRole, String action, String resourceType,
                    String resourceId, String details, String sourceIp, LocalDateTime occurredAt) {
        this.actorUserId = actorUserId;
        this.actorRole = actorRole;
        this.action = action;
        this.resourceType = resourceType;
        this.resourceId = resourceId;
        this.details = details;
        this.sourceIp = sourceIp;
        this.occurredAt = occurredAt;
    }
}
