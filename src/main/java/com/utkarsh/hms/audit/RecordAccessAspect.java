package com.utkarsh.hms.audit;

import org.aspectj.lang.JoinPoint;
import org.aspectj.lang.annotation.AfterReturning;
import org.aspectj.lang.annotation.Aspect;
import org.springframework.stereotype.Component;

import java.util.Arrays;

/**
 * Records the access after the audited method returns successfully: a rejected
 * read is not evidence that anyone saw the file.
 */
@Aspect
@Component
public class RecordAccessAspect {

    private final AuditService auditService;

    public RecordAccessAspect(AuditService auditService) {
        this.auditService = auditService;
    }

    @AfterReturning(pointcut = "@annotation(audited)", argNames = "joinPoint,audited")
    public void capture(JoinPoint joinPoint, AuditedRecordAccess audited) {
        auditService.record(
                audited.action().name(),
                audited.resourceType(),
                firstLongArgument(joinPoint),
                joinPoint.getSignature().getName());
    }

    /** The id being acted on is always passed as a Long by the record services. */
    private static String firstLongArgument(JoinPoint joinPoint) {
        return Arrays.stream(joinPoint.getArgs())
                .filter(Long.class::isInstance)
                .map(Long.class::cast)
                .findFirst()
                .map(String::valueOf)
                .orElse("-");
    }
}
