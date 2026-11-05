package com.utkarsh.hms.common.exception;

import com.utkarsh.hms.common.dto.ErrorResponse;
import jakarta.persistence.EntityNotFoundException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.dao.PessimisticLockingFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.List;

/**
 * Turns every failure into one JSON shape so the front end only has to parse one
 * error format, and so a concurrency collision reads as 409 instead of 500.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    private static final Logger log = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(ApiRequestException.class)
    public ResponseEntity<ErrorResponse> handleApiRequest(ApiRequestException ex, HttpServletRequest request) {
        return build(ex.getStatus(), request, ex.getMessage());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    public ResponseEntity<ErrorResponse> handleValidation(MethodArgumentNotValidException ex,
                                                          HttpServletRequest request) {
        List<ErrorResponse.FieldViolation> violations = ex.getBindingResult().getFieldErrors().stream()
                .map(error -> new ErrorResponse.FieldViolation(error.getField(), error.getDefaultMessage()))
                .toList();
        ErrorResponse body = ErrorResponse.of(HttpStatus.BAD_REQUEST.value(), HttpStatus.BAD_REQUEST.name(),
                "Request validation failed", request.getRequestURI(), violations);
        return ResponseEntity.status(HttpStatus.BAD_REQUEST).body(body);
    }

    @ExceptionHandler(ConstraintViolationException.class)
    public ResponseEntity<ErrorResponse> handleConstraintViolation(ConstraintViolationException ex,
                                                                   HttpServletRequest request) {
        return build(400, request, ex.getMessage());
    }

    @ExceptionHandler({HttpMessageNotReadableException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ErrorResponse> handleUnreadable(Exception ex, HttpServletRequest request) {
        return build(400, request, "Malformed request body or parameter");
    }

    /** Naming the parameter is the whole point: the caller is a Swagger form, not a compiled client. */
    @ExceptionHandler(MissingServletRequestParameterException.class)
    public ResponseEntity<ErrorResponse> handleMissingParameter(MissingServletRequestParameterException ex,
                                                                HttpServletRequest request) {
        return build(400, request, "Missing required parameter '" + ex.getParameterName() + "'");
    }

    @ExceptionHandler(HttpRequestMethodNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleMethodNotSupported(HttpRequestMethodNotSupportedException ex,
                                                                  HttpServletRequest request) {
        String message = "This endpoint does not accept " + ex.getMethod();
        String[] supported = ex.getSupportedMethods();
        if (supported != null && supported.length > 0) {
            message = message + "; it takes " + String.join(", ", supported);
        }
        return build(405, request, message);
    }

    @ExceptionHandler(HttpMediaTypeNotSupportedException.class)
    public ResponseEntity<ErrorResponse> handleUnsupportedMediaType(HttpMediaTypeNotSupportedException ex,
                                                                   HttpServletRequest request) {
        return build(415, request, "Send the body as JSON with Content-Type: application/json");
    }

    /** An unknown path falls through to the static-resource handler, which must read as 404, not 500. */
    @ExceptionHandler(NoResourceFoundException.class)
    public ResponseEntity<ErrorResponse> handleNoResource(NoResourceFoundException ex, HttpServletRequest request) {
        return build(404, request, "No endpoint matches this path");
    }

    @ExceptionHandler(EntityNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleNotFound(EntityNotFoundException ex, HttpServletRequest request) {
        return build(404, request, ex.getMessage());
    }

    @ExceptionHandler(AccessDeniedException.class)
    public ResponseEntity<ErrorResponse> handleAccessDenied(AccessDeniedException ex, HttpServletRequest request) {
        return build(403, request, "You do not have access to this resource");
    }

    @ExceptionHandler(ObjectOptimisticLockingFailureException.class)
    public ResponseEntity<ErrorResponse> handleOptimisticLock(ObjectOptimisticLockingFailureException ex,
                                                             HttpServletRequest request) {
        return build(409, request, "This row was changed by someone else, reload and try again");
    }

    /** A row lock timed out or was deadlock-victimised: same advice as a lost race, retry with another slot. */
    @ExceptionHandler(PessimisticLockingFailureException.class)
    public ResponseEntity<ErrorResponse> handlePessimisticLock(PessimisticLockingFailureException ex,
                                                              HttpServletRequest request) {
        log.warn("Lock contention while handling {}", request.getRequestURI(), ex);
        return build(409, request, "This booking is being processed by someone else, please try again");
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponse> handleIntegrity(DataIntegrityViolationException ex,
                                                        HttpServletRequest request) {
        String detail = String.valueOf(ex.getMostSpecificCause().getMessage());
        if (detail.contains("uk_appointment_slot_live")) {
            log.warn("Slot reserved by a concurrent transaction: {}", detail);
            return build(409, request, "This slot was booked by someone else, please pick another one");
        }
        if (detail.contains("uk_users_email") || detail.contains("uk_patients_email")) {
            return build(409, request, "That email address is already registered");
        }
        if (detail.contains("uk_invoices_number")) {
            return build(409, request, "Invoice number collision, please retry");
        }
        log.warn("Unhandled integrity violation", ex);
        return build(400, request, "The request conflicts with existing data");
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpected(Exception ex, HttpServletRequest request) {
        log.error("Unexpected failure while handling {}", request.getRequestURI(), ex);
        return build(500, request, "Something went wrong on our side");
    }

    private ResponseEntity<ErrorResponse> build(int status, HttpServletRequest request, String message) {
        HttpStatus resolved = HttpStatus.resolve(status) == null
                ? HttpStatus.INTERNAL_SERVER_ERROR
                : HttpStatus.valueOf(status);
        return ResponseEntity.status(resolved)
                .body(ErrorResponse.of(resolved.value(), resolved.name(), message, request.getRequestURI()));
    }
}
