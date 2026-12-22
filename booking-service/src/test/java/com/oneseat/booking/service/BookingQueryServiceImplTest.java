package com.oneseat.booking.service;

import com.oneseat.booking.dto.booking.BookingResponse;
import com.oneseat.booking.entity.Booking;
import com.oneseat.booking.entity.BookingSeat;
import com.oneseat.booking.entity.BookingSeatId;
import com.oneseat.booking.entity.BookingStatus;
import com.oneseat.booking.exception.BookingOwnershipException;
import com.oneseat.booking.exception.InvalidHoldRequestException;
import com.oneseat.booking.exception.ResourceNotFoundException;
import com.oneseat.booking.repository.BookingRepository;
import com.oneseat.booking.repository.BookingSeatRepository;
import com.oneseat.booking.service.impl.BookingQueryServiceImpl;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class BookingQueryServiceImplTest {

    @Mock
    private BookingRepository bookingRepository;

    @Mock
    private BookingSeatRepository bookingSeatRepository;

    @InjectMocks
    private BookingQueryServiceImpl bookingQueryService;

    @Test
    void shouldReturnLatestBookingAndSeatIdsForOwner() {
        UUID bookingId = UUID.randomUUID();
        UUID eventId = UUID.randomUUID();
        UUID firstSeatId = UUID.randomUUID();
        UUID secondSeatId = UUID.randomUUID();
        Booking booking = new Booking(bookingId, eventId, "user-one", BookingStatus.PENDING, 2_000L);
        List<BookingSeat> seats = List.of(
                new BookingSeat(new BookingSeatId(bookingId, firstSeatId), eventId),
                new BookingSeat(new BookingSeatId(bookingId, secondSeatId), eventId));
        when(bookingRepository.findById(bookingId)).thenReturn(Optional.of(booking));
        when(bookingSeatRepository.findById_BookingIdOrderById_SeatIdAsc(bookingId)).thenReturn(seats);

        BookingResponse response = bookingQueryService.getBooking("  user-one  ", bookingId);

        assertThat(response.bookingId()).isEqualTo(bookingId);
        assertThat(response.eventId()).isEqualTo(eventId);
        assertThat(response.userId()).isEqualTo("user-one");
        assertThat(response.seatIds()).containsExactly(firstSeatId, secondSeatId);
        assertThat(response.amountCents()).isEqualTo(2_000L);
        assertThat(response.status()).isEqualTo(BookingStatus.PENDING);
        verify(bookingSeatRepository).findById_BookingIdOrderById_SeatIdAsc(bookingId);
    }

    @Test
    void shouldRejectRequestWhenUserDoesNotOwnBooking() {
        UUID bookingId = UUID.randomUUID();
        Booking booking = new Booking(
                bookingId, UUID.randomUUID(), "owner-user", BookingStatus.PENDING, 1_000L);
        when(bookingRepository.findById(bookingId)).thenReturn(Optional.of(booking));

        assertThatThrownBy(() -> bookingQueryService.getBooking("different-user", bookingId))
                .isInstanceOf(BookingOwnershipException.class);
        verifyNoInteractions(bookingSeatRepository);
    }

    @Test
    void shouldReturnNotFoundWhenBookingDoesNotExist() {
        UUID bookingId = UUID.randomUUID();
        when(bookingRepository.findById(bookingId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> bookingQueryService.getBooking("user-one", bookingId))
                .isInstanceOf(ResourceNotFoundException.class);
        verifyNoInteractions(bookingSeatRepository);
    }

    @Test
    void shouldRejectBlankUserId() {
        assertThatThrownBy(() -> bookingQueryService.getBooking(" ", UUID.randomUUID()))
                .isInstanceOf(InvalidHoldRequestException.class);
        verifyNoInteractions(bookingRepository, bookingSeatRepository);
    }
}
