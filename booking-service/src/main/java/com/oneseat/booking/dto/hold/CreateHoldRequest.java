package com.oneseat.booking.dto.hold;

import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;

import java.util.HashSet;
import java.util.List;
import java.util.UUID;

public record CreateHoldRequest(
        @NotEmpty(message = "At least one seat must be requested.")
        @Size(max = 4, message = "A hold can contain at most four seats.")
        List<@NotNull(message = "Seat IDs must not contain null values.") UUID> seatIds) {

    @AssertTrue(message = "Seat IDs must be unique.")
    public boolean isSeatIdsUnique() {
        return seatIds == null || new HashSet<>(seatIds).size() == seatIds.size();
    }
}
