package com.learning.booking.repository;


import com.learning.booking.domain.Booking;
import com.learning.booking.domain.BookingStatus;
import com.learning.booking.domain.TimeSlot;
import com.learning.booking.dto.PageResponse;
import com.learning.booking.dto.SlotResponse;
import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

import java.time.Instant;
import java.util.*;

import static java.lang.Long.min;

@Repository
@Profile("memory")
public class InMemoryTimeSlotRepository implements TimeSlotRepository{
    private final Map<UUID, TimeSlot> storage =
            new HashMap<>();

    private final BookingRepository bookingRepository;

    public InMemoryTimeSlotRepository(BookingRepository bookingRepository) {
        this.bookingRepository = bookingRepository;
    }

    @Override
    public synchronized void save(TimeSlot timeSlot) {
        if (timeSlot == null) {
            throw new IllegalArgumentException("Time slot must not be null");
        }
        if (timeSlot.id() == null) {
            throw new IllegalArgumentException("Time slot's id must not be null");
        }
        if (storage.containsKey(timeSlot.id())) {
            throw new IllegalArgumentException("Time slot's id must be unique");
        }

        storage.put(timeSlot.id(), timeSlot);
    }

    @Override
    public synchronized Optional<TimeSlot> findById(UUID id) {
        if (id == null) {
            throw new IllegalArgumentException("Id must not be null");
        }

        return Optional.ofNullable(storage.get(id));
    }

    @Override
    public synchronized List<TimeSlot> findAll() {
        return List.copyOf(storage.values());
    }

    @Override
    public Page<TimeSlot> findPage(UUID roomId, Instant from, Instant to,
                                   int page, int size) {
        PageRequest pageRequest = PageRequest.of(page, size);

        List<TimeSlot> matchingSlots = findAll().stream()
                .filter(slot -> slot.roomId().equals(roomId))
                .filter(slot -> !slot.startsAt().isBefore(from))
                .filter(slot -> slot.startsAt().isBefore(to))
                .sorted(Comparator.comparing(TimeSlot::startsAt)
                        .thenComparing(TimeSlot::id, UuidComparator::compare))
                .toList();

        long totalElements = matchingSlots.size();
        long offset = pageRequest.getOffset();

        if (offset >= totalElements) {
            return new PageImpl<>(List.of(), pageRequest, totalElements);
        }

        int fromIndex = Math.toIntExact(offset);
        int toIndex = Math.toIntExact(Math.min(offset + size, totalElements));

        return new PageImpl<>(
                matchingSlots.subList(fromIndex, toIndex),
                pageRequest,
                totalElements
        );
    }

    @Override
    public Page<TimeSlot> findAvailablePage(UUID roomId, Instant now, Instant from, Instant to, int page, int size) {
        PageRequest pageRequest = PageRequest.of(page, size);
        List<Booking> bookings= bookingRepository.findAll();

        List<TimeSlot> matchingSlots = findAll().stream()
                .filter(slot -> slot.roomId().equals(roomId))
                .filter(slot -> !slot.startsAt().isBefore(from))
                .filter(slot -> slot.startsAt().isBefore(to))
                .filter(slot -> isSlotAvailable(slot, now, bookings))
                .sorted(Comparator.comparing(TimeSlot::startsAt)
                        .thenComparing(TimeSlot::id, UuidComparator::compare))
                .toList();

        long totalElements = matchingSlots.size();
        long offset = pageRequest.getOffset();

        if (offset >= totalElements) {
            return new PageImpl<>(List.of(), pageRequest, totalElements);
        }

        int fromIndex = Math.toIntExact(offset);
        int toIndex = Math.toIntExact(Math.min(offset + size, totalElements));

        return new PageImpl<>(
                matchingSlots.subList(fromIndex, toIndex),
                pageRequest,
                totalElements
        );
    }

    @Override
    public synchronized boolean hasSlotStartingAt(UUID roomId, Instant startsAt) {
        return storage.values().stream().anyMatch(slot ->
                slot.roomId().equals(roomId) && slot.startsAt().equals(startsAt)
        );
    }


    private boolean isSlotAvailable(TimeSlot slot, Instant now, List<Booking> bookings) {
        boolean noActiveBookings = bookings.stream()
                .filter(booking -> booking.slotId().equals(slot.id()))
                .noneMatch(booking -> booking.status() == BookingStatus.ACTIVE);

        return noActiveBookings && slot.startsAt().isAfter(now);
    }
}
