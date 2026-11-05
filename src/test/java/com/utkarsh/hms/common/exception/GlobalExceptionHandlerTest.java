package com.utkarsh.hms.common.exception;

import com.utkarsh.hms.appointment.entity.Appointment;
import com.utkarsh.hms.common.dto.ErrorResponse;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.dao.CannotAcquireLockException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.orm.ObjectOptimisticLockingFailureException;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MissingServletRequestParameterException;
import org.springframework.web.servlet.resource.NoResourceFoundException;

import java.util.List;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * One failure mode the guide calls out is a concurrency collision reading as a
 * 500. These map the exceptions that actually reach the advice and pin the status
 * and the client-facing wording.
 */
class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    private final MockHttpServletRequest request = request("/api/appointments");

    @Test
    @DisplayName("a lost slot race is a 409 with advice the patient can act on")
    void slotConstraintReadsAsConflict() {
        DataIntegrityViolationException ex = new DataIntegrityViolationException("could not execute statement",
                new RuntimeException("Duplicate entry for key 'appointments.uk_appointment_slot_live'"));

        var response = handler.handleIntegrity(ex, request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody().message())
                .isEqualTo("This slot was booked by someone else, please pick another one");
    }

    @Test
    @DisplayName("a duplicate email is a 409 naming the collision")
    void duplicateEmailReadsAsConflict() {
        DataIntegrityViolationException ex = new DataIntegrityViolationException("could not execute statement",
                new RuntimeException("Duplicate entry for key 'users.uk_users_email'"));

        assertThat(handler.handleIntegrity(ex, request).getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(handler.handleIntegrity(ex, request).getBody().message())
                .isEqualTo("That email address is already registered");
    }

    @Test
    @DisplayName("an unrecognised constraint violation stays a 400, not a leaked 500")
    void unknownViolationIsBadRequest() {
        DataIntegrityViolationException ex = new DataIntegrityViolationException("could not execute statement",
                new RuntimeException("check constraint ck_patients_gender failed"));

        assertThat(handler.handleIntegrity(ex, request).getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(handler.handleIntegrity(ex, request).getBody().message())
                .isEqualTo("The request conflicts with existing data");
    }

    @Test
    @DisplayName("losing an optimistic lock on a record edit is a 409")
    void optimisticLockReadsAsConflict() {
        var response = handler.handleOptimisticLock(
                new ObjectOptimisticLockingFailureException(Appointment.class, 12L, null), request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody().message())
                .isEqualTo("This row was changed by someone else, reload and try again");
    }

    @Test
    @DisplayName("lock contention is a retryable 409, never a 500")
    void pessimisticLockReadsAsConflict() {
        var response = handler.handlePessimisticLock(new CannotAcquireLockException("deadlock detected"), request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(response.getBody().message())
                .isEqualTo("This booking is being processed by someone else, please try again");
    }

    @Test
    @DisplayName("a denied method-level rule becomes 403 without leaking the reason")
    void accessDeniedIsGeneric() {
        var response = handler.handleAccessDenied(new AccessDeniedException("Access Denied"), request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.FORBIDDEN);
        assertThat(response.getBody().message()).isEqualTo("You do not have access to this resource");
    }

    @Test
    @DisplayName("an ApiRequestException keeps the status its service chose")
    void serviceStatusIsPassedThrough() {
        var response = handler.handleApiRequest(ApiRequestException.notFound("No doctor with id 999"), request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody().message()).isEqualTo("No doctor with id 999");
    }

    @Test
    @DisplayName("an unexpected failure logs but never returns internals")
    void unexpectedFailureIsVague() {
        var response = handler.handleUnexpected(new IllegalStateException("secret column missing"), request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
        assertThat(response.getBody().message()).isEqualTo("Something went wrong on our side");
        assertThat(response.getBody().toString()).doesNotContain("secret column");
    }

    @Test
    @DisplayName("a wrong verb is a 405 that names the verb the endpoint does take")
    void wrongVerbIsMethodNotAllowed() {
        var withSupportedList = handler.handleMethodNotSupported(
                new HttpRequestMethodNotSupportedException("GET", List.of("POST")), request);
        var withoutSupportedList = handler.handleMethodNotSupported(
                new HttpRequestMethodNotSupportedException("GET"), request);

        assertThat(withSupportedList.getStatusCode()).isEqualTo(HttpStatus.METHOD_NOT_ALLOWED);
        assertThat(withSupportedList.getBody().message())
                .isEqualTo("This endpoint does not accept GET; it takes POST");
        assertThat(withoutSupportedList.getBody().message()).isEqualTo("This endpoint does not accept GET");
    }

    @Test
    @DisplayName("a non-JSON body is a 415 that says what to send instead")
    void wrongContentTypeIsUnsupported() {
        var response = handler.handleUnsupportedMediaType(
                new HttpMediaTypeNotSupportedException("text/plain"), request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.UNSUPPORTED_MEDIA_TYPE);
        assertThat(response.getBody().message()).isEqualTo("Send the body as JSON with Content-Type: application/json");
    }

    @Test
    @DisplayName("a missing required parameter is a 400 naming it")
    void missingParameterIsBadRequest() {
        var response = handler.handleMissingParameter(
                new MissingServletRequestParameterException("doctorId", "long"), request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(response.getBody().message()).isEqualTo("Missing required parameter 'doctorId'");
    }

    @Test
    @DisplayName("an unknown path is a 404 that does not echo the static-resource wording")
    void unknownPathIsNotFound() {
        var response = handler.handleNoResource(
                new NoResourceFoundException(HttpMethod.GET, "/api/nope", "api/nope"), request);

        assertThat(response.getStatusCode()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(response.getBody().message()).isEqualTo("No endpoint matches this path");
        assertThat(response.getBody().toString()).doesNotContain("static resource");
    }

    @Test
    @DisplayName("every response carries the same shape and the request path")
    void errorShapeIsConsistent() {
        ErrorResponse body = handler.handleApiRequest(ApiRequestException.conflict("nope"), request).getBody();

        assertThat(body.status()).isEqualTo(409);
        assertThat(body.error()).isEqualTo("CONFLICT");
        assertThat(body.path()).isEqualTo("/api/appointments");
        assertThat(body.timestamp()).isNotNull();
        assertThat(body.violations()).isEmpty();
    }

    private static MockHttpServletRequest request(String uri) {
        MockHttpServletRequest request = new MockHttpServletRequest();
        request.setRequestURI(uri);
        return request;
    }
}
