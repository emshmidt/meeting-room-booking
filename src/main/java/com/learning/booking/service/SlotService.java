package com.learning.booking.service;

import com.learning.booking.config.CurrentUserProvider;
import com.learning.booking.domain.*;
import com.learning.booking.dto.CreateSlotRequest;
import com.learning.booking.dto.PageResponse;
import com.learning.booking.dto.SlotResponse;
import com.learning.booking.exception.ForbiddenOperationException;
import com.learning.booking.exception.InvalidSlotDataException;
import com.learning.booking.exception.RoomNotFoundException;
import com.learning.booking.exception.SlotAlreadyExistsException;
import com.learning.booking.repository.BookingRepository;
import com.learning.booking.repository.RoomRepository;
import com.learning.booking.repository.TimeSlotRepository;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Isolation;
import org.springframework.transaction.annotation.Transactional;

import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.temporal.ChronoUnit;
import java.util.*;

import static java.lang.Long.min;

@Service
public class SlotService {
    private final RoomRepository roomRepository;
    private final TimeSlotRepository slotRepository;
    private final BookingRepository bookingRepository;
    private final CurrentUserProvider userProvider;
    private final Clock clock;

    SlotService(RoomRepository roomRepository, TimeSlotRepository slotRepository,
                BookingRepository bookingRepository, CurrentUserProvider userProvider,
                Clock clock) {
        if (roomRepository == null) {
            throw new IllegalArgumentException("Room repository must not be null");
        }
        if (slotRepository == null) {
            throw new IllegalArgumentException("Time slot repository must not be null");
        }
        if (bookingRepository == null) {
            throw new IllegalArgumentException("Booking repository must not be null");
        }
        if (userProvider == null) {
            throw new IllegalArgumentException("User provider must not be null");
        }
        if (clock == null) {
            throw new IllegalArgumentException("Clock must not be null");
        }

        this.roomRepository = roomRepository;
        this.bookingRepository = bookingRepository;
        this.slotRepository = slotRepository;
        this.userProvider = userProvider;
        this.clock = clock;
    }

    @Transactional(readOnly = true, isolation = Isolation.REPEATABLE_READ)
    public PageResponse<SlotResponse> getPage(
            UUID roomId,
            OffsetDateTime from,
            OffsetDateTime to,
            boolean availableOnly,
            int page,
            int size
    ) {
        Optional<Room> room = roomRepository.findById(roomId);
        if (room.isEmpty()) {
            throw new RoomNotFoundException("Room was not found");
        }

        if (from == null) {
            throw new InvalidSlotDataException("from", "Начало периода обязательно");
        }
        if (to == null) {
            throw new InvalidSlotDataException("to", "Конец периода обязателен");
        }
        if (!from.isBefore(to)) {
            throw new InvalidSlotDataException("to", "Конец периода должен быть позже начала");
        }

        Instant fromInstant = from.toInstant();
        Instant toInstant = to.toInstant();
        Instant now = clock.instant();

        Page<SlotResponse> result;

        if (availableOnly) {
            result = slotRepository.findAvailablePage(roomId, now, fromInstant, toInstant, page, size)
                    .map(slot -> new SlotResponse(
                            slot.id(),
                            slot.roomId(),
                            slot.startsAt(),
                            slot.endsAt(),
                            true
                    ));;
        } else {
            Page<TimeSlot> slots = slotRepository.findPage(
                    roomId, fromInstant, toInstant, page, size);

            List<UUID> slotIds = slots.getContent().stream()
                    .map(TimeSlot::id)
                    .toList();

            Set<UUID> occupiedSlotIds = slotIds.isEmpty()
                    ? Set.of()
                    : bookingRepository.findActiveSlotIds(slotIds);

            result = slots.map(slot -> new SlotResponse(
                    slot.id(),
                    slot.roomId(),
                    slot.startsAt(),
                    slot.endsAt(),
                    slot.startsAt().isAfter(now) && !occupiedSlotIds.contains(slot.id())
            ));
        }

        return new PageResponse<>(
                result.getContent(),
                result.getNumber(),
                result.getSize(),
                result.getTotalElements()
        );

    }

    @Transactional
    public synchronized SlotResponse createSlot(UUID roomId,CreateSlotRequest slotRequest) {
        User user = userProvider.getCurrentUser();
        Instant now = clock.instant();

        if (user.role() != Role.ADMIN) {
            throw new ForbiddenOperationException("Only ADMIN can create a new slot");
        }

        Optional<Room> room = roomRepository.findById(roomId);
        if (room.isEmpty()) {
            throw new RoomNotFoundException("Room was not found");
        }

        Instant startsAt = slotRequest.startsAt().toInstant();
        Instant endsAt = slotRequest.endsAt().toInstant();

        if (!startsAt.equals(startsAt.truncatedTo(ChronoUnit.HOURS))) {
            throw new InvalidSlotDataException("startsAt", "Слот должен начинаться в целый час UTC");
        }

        if (!Duration.between(startsAt, endsAt)
                .equals(Duration.ofMinutes(60))) {
            throw new InvalidSlotDataException("endsAt", "Слот должен длиться 60 минут");
        }


        List<TimeSlot> slots = slotRepository.findAll();
        List<TimeSlot> roomSlots = slots.stream()
                .filter(slot -> slot.roomId().equals(roomId))
                .filter(slot -> slot.startsAt().equals(startsAt))
                .toList();
        if (!roomSlots.isEmpty()) {
            throw new SlotAlreadyExistsException("Slot for this room with this startsAt already exists");
        }

        TimeSlot newSlot = new TimeSlot(
                UUID.randomUUID(), roomId, startsAt, endsAt
                );

        slotRepository.save(newSlot);

        return new SlotResponse(
                newSlot.id(), newSlot.roomId(), newSlot.startsAt(), newSlot.endsAt(),
                isSlotAvailable(newSlot, now, bookingRepository.findAll())
        );
    }


    private boolean isSlotAvailable(TimeSlot slot, Instant now, List<Booking> bookings) {
        boolean noActiveBookings = bookings.stream()
                .filter(booking -> booking.slotId().equals(slot.id()))
                .noneMatch(booking -> booking.status() == BookingStatus.ACTIVE);

        return noActiveBookings && slot.startsAt().isAfter(now);
    }

}
