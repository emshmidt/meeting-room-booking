package com.learning.booking.repository;

import com.learning.booking.domain.Room;
import com.learning.booking.persistence.entity.RoomEntity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
@Profile("postgres")
public class JpaRoomRepository implements RoomRepository {
    private final RoomJpaRepository jpaRoomJpaRepository;
    @PersistenceContext
    private EntityManager entityManager;

    public JpaRoomRepository(RoomJpaRepository jpaRoomJpaRepository) {
        this.jpaRoomJpaRepository = jpaRoomJpaRepository;
    }

    private Room toDomain(RoomEntity entity) {
        return new Room(
                entity.getId(), entity.getName(), entity.getCapacity(),
                entity.isHasProjector(), entity.getDescription()
        );
    }

    private RoomEntity toEntity(Room room) {
        return new RoomEntity(room.id(), room.name(), room.capacity(), room.hasProjector(), room.description());
    }

    @Override
    public void save(Room room) {
        RoomEntity entity = toEntity(room);
        entityManager.persist(entity);
    }

    @Override
    public Optional<Room> findById(UUID id) {
        return jpaRoomJpaRepository.findById(id).map(this::toDomain);
    }

    @Override
    public List<Room> findAll() {
        return jpaRoomJpaRepository.findAll().stream().map(this::toDomain).toList();
    }
}
