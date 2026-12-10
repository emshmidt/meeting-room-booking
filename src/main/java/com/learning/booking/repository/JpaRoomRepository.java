package com.learning.booking.repository;

import com.learning.booking.domain.Room;
import com.learning.booking.persistence.entity.RoomEntity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.*;
import org.springframework.stereotype.Repository;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
@Profile("postgres")
public class JpaRoomRepository implements RoomRepository {
    private final RoomJpaRepository roomJpaRepository;
    @PersistenceContext
    private EntityManager entityManager;

    public JpaRoomRepository(RoomJpaRepository jpaRoomJpaRepository) {
        this.roomJpaRepository = jpaRoomJpaRepository;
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
        return roomJpaRepository.findById(id).map(this::toDomain);
    }

    @Override
    public List<Room> findAll() {
        return roomJpaRepository.findAll().stream().map(this::toDomain).toList();
    }

    @Override
    public Page<Room> findPage(Integer minCapacity, int page, int size) {
        Pageable pageable = PageRequest.of(
                page,
                size,
                Sort.by(Sort.Direction.ASC, "capacity", "id")
        );

        long offset = pageable.getOffset();
        long totalElements;

        if (offset > Integer.MAX_VALUE) {
            if (minCapacity == null) {
                totalElements = roomJpaRepository.count();
            } else {
                totalElements = roomJpaRepository.countByCapacityGreaterThanEqual(minCapacity);
            }

            if (offset >= totalElements) {
                return new PageImpl<>(List.of(), pageable, totalElements);
            } else {
                return findPageWithLargeOffset(minCapacity, pageable, totalElements);
            }
        }

        Page<RoomEntity> result;
        if (minCapacity == null) {
            result = roomJpaRepository.findAll(pageable);
        } else {
            result = roomJpaRepository.findByCapacityGreaterThanEqual(minCapacity, pageable);
        }

        return result.map(this::toDomain);
    }

    private Page<Room> findPageWithLargeOffset(
            Integer minCapacity, Pageable pageable, long totalElements) {
        List<?> rows;

        if (minCapacity == null) {
            String sql = """
                                 SELECT r.*
                                 FROM public.rooms r
                                 ORDER BY r.capacity ASC, r.id ASC
                                 LIMIT :size OFFSET :offset
                            """;
            rows = entityManager.createNativeQuery(sql, RoomEntity.class)
                    .setParameter("size", pageable.getPageSize())
                    .setParameter("offset", pageable.getOffset())
                    .getResultList();
        } else {
            String sql =
                    """
                                 SELECT r.*
                                 FROM public.rooms r
                                 WHERE r.capacity >= :minCapacity
                                 ORDER BY r.capacity ASC, r.id ASC
                                 LIMIT :size OFFSET :offset
                            """;

            rows = entityManager.createNativeQuery(sql, RoomEntity.class)
                    .setParameter("minCapacity", minCapacity)
                    .setParameter("size", pageable.getPageSize())
                    .setParameter("offset", pageable.getOffset())
                    .getResultList();
        }
        List<Room> rooms = rows.stream()
                .map(RoomEntity.class::cast)
                .map(this::toDomain)
                .toList();

        return new PageImpl<>(rooms, pageable, totalElements);
    }


}
