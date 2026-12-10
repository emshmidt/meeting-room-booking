package com.learning.booking.service;

import com.learning.booking.config.CurrentUserProvider;
import com.learning.booking.domain.*;
import com.learning.booking.dto.BookingResponse;
import com.learning.booking.dto.CreateBookingRequest;
import com.learning.booking.dto.PageResponse;
import com.learning.booking.exception.*;
import com.learning.booking.repository.BookingHistoryReader;
import com.learning.booking.repository.BookingRepository;
import com.learning.booking.repository.TimeSlotRepository;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.awt.print.Book;
import java.time.Clock;
import java.time.Instant;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;

import static java.lang.Long.min;

@Service
public class BookingService {
    private final BookingRepository bookingRepository;
    private final TimeSlotRepository slotRepository;
    private final CurrentUserProvider provider;
    private final Clock clock;
    private final BookingHistoryReader bookingHistoryReader;

    BookingService(BookingRepository bookingRepository,
                   TimeSlotRepository slotRepository,
                   CurrentUserProvider provider,
                   Clock clock,
                   BookingHistoryReader reader
                   ) {
        if (bookingRepository == null) {
            throw new IllegalArgumentException("Booking repository must not be null");
        }
        if (slotRepository == null) {
            throw new IllegalArgumentException("Slot repository must not be null");
        }
        if (provider == null) {
            throw new IllegalArgumentException("User provider must not be null");
        }
        if (clock == null) {
            throw new IllegalArgumentException("Clock must not be null");
        }
        if (reader == null) {
            throw new IllegalArgumentException("BookingHistoryReader must not be null");
        }

        this.bookingRepository = bookingRepository;
        this.slotRepository = slotRepository;
        this.provider = provider;
        this.clock = clock;
        this.bookingHistoryReader = reader;
    }

    @Transactional
    public synchronized BookingResponse createBooking(CreateBookingRequest bookingRequest) {
        User user = provider.getCurrentUser();

        TimeSlot slot = slotRepository.findById(bookingRequest.slotId())
                .orElseThrow(() -> new SlotNotFoundException("Slot was not found"));

        Instant now = clock.instant();
        if (!slot.startsAt().isAfter(now)) {
            throw new SlotAlreadyStartedException("Slot already started");
        }

        if (bookingRepository.findAll().stream().filter(b -> b.slotId().equals(bookingRequest.slotId()))
                .anyMatch(b -> b.status() == BookingStatus.ACTIVE)) {
            throw new SlotAlreadyBookedException("Slot already booked");
        }

        Booking booking = new Booking(UUID.randomUUID(), user.id(), bookingRequest.slotId(), BookingStatus.ACTIVE, now);

        Booking savedBooking = bookingRepository.save(booking);
        return toBookingResponse(savedBooking, slot);
    }

    @Transactional(readOnly = true)
    public BookingResponse getBooking(UUID bookingId) {
        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new BookingNotFoundException("Booking was not found"));

        User user = provider.getCurrentUser();

        if (user.role() != Role.ADMIN && !user.id().equals(booking.userId())) {
            throw new ForbiddenOperationException("Only ADMIN and owner can get booking");
        }

        TimeSlot slot = slotRepository.findById(booking.slotId())
                .orElseThrow(() -> new BookingSlotMissingException("Internal server error"));

        return toBookingResponse(booking, slot);
    }

    private BookingResponse toBookingResponse(Booking booking, TimeSlot slot) {
        return new BookingResponse(
                booking.id(), booking.userId(), booking.slotId(),
                booking.status(), booking.createdAt(),
                slot.roomId(), slot.startsAt(), slot.endsAt()
        );
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResponse<BookingResponse> getPage(
            BookingStatus bookingStatus,
            int page,
            int size
    ) {
        UUID userId = provider.getCurrentUser().id();

        Page<BookingResponse> result = bookingHistoryReader.findHistoryPage(userId, bookingStatus, page, size);

        return new PageResponse<>(
                result.getContent(),
                result.getNumber(),
                result.getSize(),
                result.getTotalElements()
        );
    }

    @Transactional
    public synchronized void cancelBooking(UUID bookingId) {
        if (bookingId == null) {
            throw new InvalidBookingDataException("Id must not be null");
        }

        Booking booking = bookingRepository.findById(bookingId)
                .orElseThrow(() -> new BookingNotFoundException("Booking not found"));

        User user = provider.getCurrentUser();

        if (!user.id().equals(booking.userId()) && !user.role().equals(Role.ADMIN)) {
            throw new ForbiddenOperationException("Only owner or ADMIN can update booking");
        }

        if (booking.status().equals(BookingStatus.CANCELLED)) {
            return;
        }

        TimeSlot slot = slotRepository.findById(booking.slotId())
                .orElseThrow(() -> new BookingSlotMissingException("Internal server error"));
        Instant now = clock.instant();

        if (!slot.startsAt().isAfter(now)) {
            throw new CancellationClosedException("Slot already started");
        }

        bookingRepository.updateStatus(bookingId, BookingStatus.CANCELLED);
    }




}
