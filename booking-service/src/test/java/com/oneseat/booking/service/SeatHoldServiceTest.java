package com.oneseat.booking.service;

import com.oneseat.booking.dto.hold.CreateHoldRequest;
import com.oneseat.booking.dto.hold.HoldResponse;
import com.oneseat.booking.entity.Seat;
import com.oneseat.booking.exception.HoldOwnershipException;
import com.oneseat.booking.exception.ResourceNotFoundException;
import com.oneseat.booking.exception.SeatUnavailableException;
import com.oneseat.booking.redis.RedisSeatHoldStore;
import com.oneseat.booking.repository.BookingSeatRepository;
import com.oneseat.booking.repository.EventRepository;
import com.oneseat.booking.repository.SeatRepository;
import com.oneseat.booking.service.impl.SeatHoldServiceImpl;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import tools.jackson.databind.ObjectMapper;

import java.time.Duration;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class SeatHoldServiceTest {

    private static final Duration HOLD_TTL = Duration.ofMinutes(5);

    @Mock private EventRepository eventRepository;
    @Mock private SeatRepository seatRepository;
    @Mock private BookingSeatRepository bookingSeatRepository;
    @Mock private RedisSeatHoldStore redisSeatHoldStore;

    private SeatHoldServiceImpl seatHoldService;

    @BeforeEach
    void setUp() {
        seatHoldService = new SeatHoldServiceImpl(eventRepository, seatRepository, bookingSeatRepository,
                redisSeatHoldStore, new ObjectMapper(), HOLD_TTL);
    }

    @Test
    void shouldCreateHoldWhenSeatsAreAvailable() {
        UUID eventId = UUID.randomUUID();
        UUID seatId = UUID.randomUUID();
        List<UUID> seatIds = List.of(seatId);
        when(eventRepository.existsById(eventId)).thenReturn(true);
        when(seatRepository.findByEventIdAndIdIn(eventId, seatIds))
                .thenReturn(List.of(new Seat(seatId, eventId, "A1")));
        when(bookingSeatRepository.findByEventIdAndReleasedAtIsNull(eventId)).thenReturn(List.of());
        when(redisSeatHoldStore.tryHoldSeats(eq(eventId), eq(seatIds), anyString(), anyString(), eq(HOLD_TTL)))
                .thenReturn(true);

        HoldResponse response = seatHoldService.createHold(eventId, "user-one", new CreateHoldRequest(seatIds));

        assertEquals(eventId, response.eventId());
        assertEquals(seatIds, response.seatIds());
        org.assertj.core.api.Assertions.assertThat(response.holdToken()).startsWith(eventId + ".");
        org.assertj.core.api.Assertions.assertThat(response.expiresAt()).isNotNull();
        verify(redisSeatHoldStore).tryHoldSeats(eq(eventId), eq(seatIds), anyString(), anyString(), eq(HOLD_TTL));
    }

    @Test
    void shouldRejectMoreThanFourSeatsBeforeCallingRepositoriesOrRedis() {
        List<UUID> seatIds = List.of(
                UUID.randomUUID(), UUID.randomUUID(), UUID.randomUUID(),
                UUID.randomUUID(), UUID.randomUUID());

        assertThrows(com.oneseat.booking.exception.InvalidHoldRequestException.class,
                () -> seatHoldService.createHold(
                        UUID.randomUUID(), "user-one", new CreateHoldRequest(seatIds)));

        verifyNoInteractions(eventRepository, seatRepository, bookingSeatRepository, redisSeatHoldStore);
    }

    @Test
    void shouldRejectHoldWhenRedisReportsSeatAlreadyHeld() {
        UUID eventId = UUID.randomUUID();
        UUID seatId = UUID.randomUUID();
        List<UUID> seatIds = List.of(seatId);
        when(eventRepository.existsById(eventId)).thenReturn(true);
        when(seatRepository.findByEventIdAndIdIn(eventId, seatIds))
                .thenReturn(List.of(new Seat(seatId, eventId, "A1")));
        when(bookingSeatRepository.findByEventIdAndReleasedAtIsNull(eventId)).thenReturn(List.of());
        when(redisSeatHoldStore.tryHoldSeats(eq(eventId), eq(seatIds), anyString(), anyString(), eq(HOLD_TTL)))
                .thenReturn(false);

        assertThrows(SeatUnavailableException.class,
                () -> seatHoldService.createHold(eventId, "user-two", new CreateHoldRequest(seatIds)));
    }

    @Test
    void shouldReturnNotFoundWhenEventDoesNotExist() {
        UUID eventId = UUID.randomUUID();
        when(eventRepository.existsById(eventId)).thenReturn(false);

        assertThrows(ResourceNotFoundException.class,
                () -> seatHoldService.createHold(eventId, "user-one",
                        new CreateHoldRequest(List.of(UUID.randomUUID()))));
        verify(seatRepository, never()).findByEventIdAndIdIn(eq(eventId), org.mockito.ArgumentMatchers.anyList());
    }

    @Test
    void shouldRejectSeatsAlreadyClaimedByAnActiveBooking() {
        UUID eventId = UUID.randomUUID();
        UUID seatId = UUID.randomUUID();
        List<UUID> seatIds = List.of(seatId);
        when(eventRepository.existsById(eventId)).thenReturn(true);
        when(seatRepository.findByEventIdAndIdIn(eventId, seatIds))
                .thenReturn(List.of(new Seat(seatId, eventId, "A1")));
        when(bookingSeatRepository.findByEventIdAndReleasedAtIsNull(eventId))
                .thenReturn(List.of(new com.oneseat.booking.entity.BookingSeat(
                        new com.oneseat.booking.entity.BookingSeatId(UUID.randomUUID(), seatId), eventId)));

        assertThrows(SeatUnavailableException.class,
                () -> seatHoldService.createHold(eventId, "user-one", new CreateHoldRequest(seatIds)));
        verify(redisSeatHoldStore, never()).tryHoldSeats(eq(eventId), eq(seatIds), anyString(), anyString(), eq(HOLD_TTL));
    }

    @Test
    void shouldReleaseHoldWhenRedisConfirmsTheOwner() {
        when(redisSeatHoldStore.releaseHold("hold-token", "user-one"))
                .thenReturn(RedisSeatHoldStore.ReleaseResult.RELEASED);

        seatHoldService.releaseHold("hold-token", "user-one");

        verify(redisSeatHoldStore).releaseHold("hold-token", "user-one");
    }

    @Test
    void shouldRejectReleaseWhenCallerDoesNotOwnTheHold() {
        when(redisSeatHoldStore.releaseHold("hold-token", "user-two"))
                .thenReturn(RedisSeatHoldStore.ReleaseResult.NOT_OWNER);

        assertThrows(HoldOwnershipException.class,
                () -> seatHoldService.releaseHold("hold-token", "user-two"));
    }

    @Test
    void shouldReturnNotFoundWhenHoldDoesNotExistOrHasExpired() {
        when(redisSeatHoldStore.releaseHold("hold-token", "user-one"))
                .thenReturn(RedisSeatHoldStore.ReleaseResult.NOT_FOUND);

        assertThrows(ResourceNotFoundException.class,
                () -> seatHoldService.releaseHold("hold-token", "user-one"));
    }

    @Test
    void shouldRejectBlankUserIdBeforeCallingRedis() {
        assertThrows(com.oneseat.booking.exception.InvalidHoldRequestException.class,
                () -> seatHoldService.releaseHold("hold-token", " "));

        verifyNoMoreInteractions(redisSeatHoldStore);
    }

}
