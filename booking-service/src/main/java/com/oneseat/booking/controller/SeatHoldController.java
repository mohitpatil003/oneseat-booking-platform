package com.oneseat.booking.controller;

import com.oneseat.booking.dto.hold.CreateHoldRequest;
import com.oneseat.booking.dto.hold.HoldResponse;
import com.oneseat.booking.service.SeatHoldService;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
public class SeatHoldController {

    private final SeatHoldService seatHoldService;

    public SeatHoldController(SeatHoldService seatHoldService) {
        this.seatHoldService = seatHoldService;
    }

    @PostMapping("/events/{eventId}/holds")
    public ResponseEntity<HoldResponse> createHold(
            @PathVariable UUID eventId,
            @RequestHeader("userId") String userId,
            @Valid @RequestBody CreateHoldRequest request) {
        return ResponseEntity.status(HttpStatus.CREATED)
                .body(seatHoldService.createHold(eventId, userId, request));
    }

    @DeleteMapping("/holds/{holdToken}")
    public ResponseEntity<Void> releaseHold(
            @PathVariable String holdToken,
            @RequestHeader("userId") String userId) {
        seatHoldService.releaseHold(holdToken, userId);
        return ResponseEntity.noContent().build();
    }

}
