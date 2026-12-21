package com.oneseat.booking.dto.booking;

import jakarta.validation.constraints.NotBlank;

public record ConfirmBookingRequest(
        @NotBlank String holdToken) {
}
