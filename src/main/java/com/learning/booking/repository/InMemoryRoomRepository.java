package com.learning.booking.repository;

import com.learning.booking.domain.Room;
import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Repository;

import java.util.*;

import static java.lang.Long.min;

@Repository
@Profile("memory")
public class InMemoryRoomRepository implements RoomRepository{
    private final Map<UUID, Room> storage =
            new HashMap<>();

    @Override
    public synchronized void save(Room room) {
        if (room == null) {
            throw new IllegalArgumentException("Room must not be null");
        }
        if (room.id() == null) {
            throw new IllegalArgumentException("Room's id must not be null");
        }
        if (storage.containsKey(room.id())) {
            throw new IllegalArgumentException("Room's id must be unique");
        }

        storage.put(room.id(), room);
    }

    @Override
    public synchronized Optional<Room> findById(UUID id) {
        if (id == null) {
            throw new IllegalArgumentException("Id must not be null");
        }

        return Optional.ofNullable(storage.get(id));
    }

    @Override
    public synchronized List<Room> findAll() {
        return List.copyOf(storage.values());
    }

    @Override
    public Page<Room> findPage(Integer minCapacity, int page, int size) {
        List<Room> rooms = findAll();
        List<Room> filteredRooms;

        if (minCapacity != null) {
            filteredRooms = rooms.stream().filter(room -> room.capacity() >= minCapacity).toList();
        } else {
            filteredRooms = rooms;
        }

        long totalElements = filteredRooms.size();

        List<Room> sortedRooms = filteredRooms.stream().sorted(
                        Comparator.comparing(Room::capacity)
                                .thenComparing(Room::id, UuidComparator::compare)
                )
                .toList();

        long offset = (long) page * size;

        List<Room> roomsOnPage;

        if (offset >= totalElements) {
            roomsOnPage = List.of();
        } else {
            int fromIndex = Math.toIntExact(offset);

            int toIndex = Math.toIntExact(min(offset + size, totalElements));

            roomsOnPage = sortedRooms.subList(fromIndex, toIndex);
        }

        return new PageImpl<>(
                roomsOnPage,
                PageRequest.of(page, size),
                filteredRooms.size()
        );
    }
}
