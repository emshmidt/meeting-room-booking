package com.learning.booking.repository;


import com.learning.booking.domain.Booking;
import com.learning.booking.domain.BookingStatus;
import com.learning.booking.dto.BookingResponse;
import com.learning.booking.exception.BookingNotFoundException;
import com.learning.booking.exception.BookingSlotMissingException;
import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

import java.util.*;

import static java.lang.Long.min;

@Repository
@Profile("memory")
public class InMemoryBookingRepository implements BookingRepository{
    private final Map<UUID, Booking> storage =
            new HashMap<>();

    @Override
    public synchronized Booking save(Booking booking) {
        if (booking == null) {
            throw new IllegalArgumentException("Booking must not be null");
        }
        if (booking.id() == null) {
            throw new IllegalArgumentException("Booking's id must not be null");
        }
        if (storage.containsKey(booking.id())) {
            throw new IllegalArgumentException("Booking's id must be unique");
        }

        storage.put(booking.id(), booking);
        return booking;
    }

    @Override
    public synchronized Optional<Booking> findById(UUID id) {
        if (id == null) {
            throw new IllegalArgumentException("Id must not be null");
        }

        return Optional.ofNullable(storage.get(id));
    }

    @Override
    public synchronized List<Booking> findAll() {
        return List.copyOf(storage.values());
    }

    @Override
    public synchronized void updateStatus(UUID bookingId, BookingStatus status) {
        if (bookingId == null) {
            throw new IllegalArgumentException("Booking id must not be null");
        }
        if (status == null) {
            throw new IllegalArgumentException("Status must not be null");
        }

        Booking booking = storage.get(bookingId);

        if (booking == null) {
            throw new BookingNotFoundException("Booking not found");
        }

        Booking newBooking = new Booking(
                bookingId, booking.userId(), booking.slotId(),status, booking.createdAt()
        );

        storage.replace(bookingId, booking, newBooking);
    }

    @Override
    public Set<UUID> findActiveSlotIds(List<UUID> slotIds) {
        return Set.copyOf(findAll().stream()
                .filter(s -> s.status().equals(BookingStatus.ACTIVE))
                .map(Booking::slotId)
                .filter(slotIds::contains)
                .toList());
    }

    @Override
    public Page<Booking> findPage(UUID userId, BookingStatus status, int page, int size) {
        List<Booking> bookings = findAll();

        List<Booking> usersBookings = bookings.stream()
                .filter(b -> b.userId().equals(userId))
                .toList();

        List<Booking> filteredBookings;

        if (status == null) {
            filteredBookings = usersBookings;
        } else {
            filteredBookings = usersBookings.stream()
                    .filter(b -> b.status().equals(status))
                    .toList();
        }

        long totalElements = filteredBookings.size();

        List<Booking> sortedBookings = filteredBookings.stream().sorted(
                        Comparator.comparing(Booking::createdAt)
                                .thenComparing(Booking::id, UuidComparator::compare)
                                .reversed()
                )
                .toList();

        long offset = (long) page * size;

        List<Booking> bookingsOnPage;

        if (offset >= totalElements) {
            bookingsOnPage = List.of();
        } else {
            int fromIndex = Math.toIntExact(offset);

            int toIndex = Math.toIntExact(min(offset + size, totalElements));

            bookingsOnPage = sortedBookings.subList(fromIndex, toIndex);
        }

        return new PageImpl<>(
                bookingsOnPage,
                PageRequest.of(page, size),
                filteredBookings.size()
        );
    }

    @Override
    public synchronized boolean hasActiveBookingForSlot(UUID slotId) {
        return storage.values().stream().anyMatch(
                booking ->
                booking.slotId().equals(slotId) && booking.status() == BookingStatus.ACTIVE
        );
    }

    @Override
    public Optional<Booking> findForUpdateById(UUID id) {
        return findById(id);
    }
}
