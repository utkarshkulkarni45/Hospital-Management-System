package com.utkarsh.hms.audit;

import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Marks a method whose access to a medical record must be written to the audit
 * trail, including plain reads. Without this, "who looked at this file" cannot be
 * answered after the fact.
 */
@Target(ElementType.METHOD)
@Retention(RetentionPolicy.RUNTIME)
public @interface AuditedRecordAccess {

    enum Action { READ, WRITE }

    Action action();

    String resourceType() default "MEDICAL_RECORD";
}
