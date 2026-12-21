package com.learning.booking.service;

import com.learning.booking.config.CurrentUserProvider;
import com.learning.booking.domain.*;
import com.learning.booking.dto.BookingResponse;
import com.learning.booking.dto.CreateBookingRequest;
import com.learning.booking.exception.ForbiddenOperationException;
import com.learning.booking.repository.BookingHistoryReader;
import com.learning.booking.repository.BookingRepository;
import com.learning.booking.repository.TimeSlotRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.Clock;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

@ExtendWith(MockitoExtension.class)
public class BookingServiceMockitoTest {

    @Mock
    BookingRepository bookingRepository;
    @Mock
    TimeSlotRepository slotRepository;
    @Mock
    CurrentUserProvider provider;
    @Mock
    BookingHistoryReader historyReader;

    @Test
    void shouldRejectCancellationOfAnotherUsersActiveBooking() {
        Clock clock = Clock.fixed(Instant.parse("2030-01-14T10:00:00Z"), ZoneOffset.UTC);

        BookingService service = new BookingService(bookingRepository, slotRepository, provider, clock, historyReader);

        UUID slotId = UUID.randomUUID();

        User owner = new User(UUID.randomUUID(), "Anna", "anna@example.com", Role.USER);
        User otherUser = new User(UUID.randomUUID(), "Boris", "boris@example.com", Role.USER);

        Booking booking = new Booking(
                UUID.randomUUID(),
                owner.id(),
                slotId,
                BookingStatus.ACTIVE,
                Instant.parse("2030-01-14T09:00:00Z")
        );

        UUID bookingId = booking.id();

        when(bookingRepository.findForUpdateById(booking.id()))
                .thenReturn(Optional.of(booking));

        when(provider.getCurrentUser()).thenReturn(otherUser);

        assertThrows(ForbiddenOperationException.class,
                () -> service.cancelBooking(bookingId));

        verify(bookingRepository, never()).updateStatus(any(), any());
    }

    @Test
    void shouldSaveNewBookingWithCurrentUserAsOwner() {
        Clock clock = Clock.fixed(Instant.parse("2030-01-14T10:00:00Z"), ZoneOffset.UTC);

        BookingService service = new BookingService(bookingRepository, slotRepository, provider, clock, historyReader);

        UUID slotId = UUID.randomUUID();

        User owner = new User(UUID.randomUUID(), "Anna", "anna@example.com", Role.USER);

        TimeSlot timeSlot = new TimeSlot(
                slotId, UUID.randomUUID(),
                Instant.parse("2030-01-14T13:00:00Z"), Instant.parse("2030-01-14T14:00:00Z"));


        when(provider.getCurrentUser()).thenReturn(owner);
        when(slotRepository.findById(slotId)).thenReturn(Optional.of(timeSlot));
        when(bookingRepository.hasActiveBookingForSlot(slotId)).thenReturn(false);
        when(bookingRepository.save(any(Booking.class)))
                .thenAnswer(invocation -> invocation.getArgument(0));

        BookingResponse response = service.createBooking(new CreateBookingRequest(slotId));

        ArgumentCaptor<Booking> captor = ArgumentCaptor.forClass(Booking.class);
        verify(bookingRepository).save(captor.capture());
        Booking savedBooking = captor.getValue();

        assertEquals(owner.id(), savedBooking.userId());
        assertEquals(slotId, savedBooking.slotId());
        assertEquals(BookingStatus.ACTIVE, savedBooking.status());

        assertEquals(savedBooking.id(), response.id());
        assertEquals(savedBooking.userId(), response.userId());
    }
}
