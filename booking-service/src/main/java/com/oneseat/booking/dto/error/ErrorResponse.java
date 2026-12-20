package com.oneseat.booking.dto.error;

public record ErrorResponse(String code, String message, String correlationId) {
}
