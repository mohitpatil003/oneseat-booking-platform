package com.oneseat.booking.dto.event;

import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import java.time.Instant;

public record CreateEventRequest(
        @NotBlank @Size(max = 255) String name,
        @NotNull Instant startsAt,
        @NotNull @Min(1) @Max(10000) Integer seatCount
) {
}
