package com.utkarsh.hms.audit.repository;

import com.utkarsh.hms.audit.entity.AuditLog;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

public interface AuditLogRepository extends JpaRepository<AuditLog, Long> {

    Page<AuditLog> findByResourceTypeAndResourceIdOrderByOccurredAtDesc(String resourceType,
                                                                        String resourceId,
                                                                        Pageable pageable);

    Page<AuditLog> findByActorUserIdOrderByOccurredAtDesc(Long actorUserId, Pageable pageable);

    Page<AuditLog> findByResourceTypeOrderByOccurredAtDesc(String resourceType, Pageable pageable);
}
