package com.oneseat.booking.exception;

import com.oneseat.booking.common.CorrelationIdFilter;
import com.oneseat.booking.dto.error.ErrorResponse;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.ConstraintViolationException;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.redis.RedisConnectionFailureException;
import org.springframework.data.redis.RedisSystemException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import java.util.UUID;

@RestControllerAdvice
public class GlobalExceptionHandler {

    @ExceptionHandler({MethodArgumentNotValidException.class, HttpMessageNotReadableException.class,
            ConstraintViolationException.class, InvalidHoldRequestException.class,
            MissingRequestHeaderException.class, MethodArgumentTypeMismatchException.class})
    public ResponseEntity<ErrorResponse> handleBadRequest(Exception exception, HttpServletRequest request) {
        return response(HttpStatus.BAD_REQUEST, "BAD_REQUEST", "The request is invalid.", request);
    }

    @ExceptionHandler(ResourceNotFoundException.class)
    public ResponseEntity<ErrorResponse> handleNotFound(ResourceNotFoundException exception,
            HttpServletRequest request) {
        return response(HttpStatus.NOT_FOUND, "RESOURCE_NOT_FOUND", exception.getMessage(), request);
    }

    @ExceptionHandler(SeatUnavailableException.class)
    public ResponseEntity<ErrorResponse> handleSeatUnavailable(
            SeatUnavailableException exception, HttpServletRequest request) {
        return response(HttpStatus.CONFLICT, "SEAT_UNAVAILABLE", exception.getMessage(), request);
    }

    @ExceptionHandler(DataIntegrityViolationException.class)
    public ResponseEntity<ErrorResponse> handleDataIntegrityViolation(
            DataIntegrityViolationException exception, HttpServletRequest request) {
        if (isActiveSeatClaimViolation(exception)) {
            return response(HttpStatus.CONFLICT, "SEAT_UNAVAILABLE",
                    "One or more seats have already been claimed by another booking.", request);
        }
        return response(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR",
                "A database integrity constraint was violated.", request);
    }

    private boolean isActiveSeatClaimViolation(Throwable exception) {
        for (Throwable cause = exception; cause != null; cause = cause.getCause()) {
            if (cause instanceof org.hibernate.exception.ConstraintViolationException violation
                    && "uq_booking_seats_active_seat".equals(violation.getConstraintName())) {
                return true;
            }
        }
        return false;
    }

    @ExceptionHandler(IdempotencyConflictException.class)
    public ResponseEntity<ErrorResponse> handleIdempotencyConflict(
            IdempotencyConflictException exception, HttpServletRequest request) {
        return response(HttpStatus.CONFLICT, "IDEMPOTENCY_CONFLICT", exception.getMessage(), request);
    }

    @ExceptionHandler(HoldOwnershipException.class)
    public ResponseEntity<ErrorResponse> handleHoldOwnership(HoldOwnershipException exception,
            HttpServletRequest request) {
        return response(HttpStatus.FORBIDDEN, "HOLD_NOT_OWNED", exception.getMessage(), request);
    }

    @ExceptionHandler(BookingOwnershipException.class)
    public ResponseEntity<ErrorResponse> handleBookingOwnership(BookingOwnershipException exception,
            HttpServletRequest request) {
        return response(HttpStatus.FORBIDDEN, "BOOKING_NOT_OWNED", exception.getMessage(), request);
    }

    @ExceptionHandler({DataAccessException.class, RedisConnectionFailureException.class,
            RedisSystemException.class})
    public ResponseEntity<ErrorResponse> handleDependencyUnavailable(Exception exception,
            HttpServletRequest request) {
        return response(HttpStatus.SERVICE_UNAVAILABLE, "DEPENDENCY_UNAVAILABLE",
                "A required data service is temporarily unavailable.", request);
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ErrorResponse> handleUnexpectedError(Exception exception, HttpServletRequest request) {
        return response(HttpStatus.INTERNAL_SERVER_ERROR, "INTERNAL_ERROR",
                "An unexpected error occurred.", request);
    }

    private ResponseEntity<ErrorResponse> response(HttpStatus status, String code, String message,
            HttpServletRequest request) {
        Object id = request.getAttribute(CorrelationIdFilter.CORRELATION_ID_ATTRIBUTE);
        String correlationId = id == null ? UUID.randomUUID().toString() : id.toString();
        return ResponseEntity.status(status).body(new ErrorResponse(code, message, correlationId));
    }
}
