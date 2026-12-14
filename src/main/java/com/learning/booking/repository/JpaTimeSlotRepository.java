package com.learning.booking.repository;

import com.learning.booking.domain.BookingStatus;
import com.learning.booking.domain.TimeSlot;
import com.learning.booking.persistence.entity.RoomEntity;
import com.learning.booking.persistence.entity.TimeSlotEntity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.*;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
@Profile("postgres")
public class JpaTimeSlotRepository implements TimeSlotRepository {
    private final TimeSlotJpaRepository timeSlotJpaRepository;
    @PersistenceContext
    private EntityManager entityManager;

    public JpaTimeSlotRepository(TimeSlotJpaRepository timeSlotJpaRepository) {
        this.timeSlotJpaRepository = timeSlotJpaRepository;
    }

    private TimeSlot toDomain(TimeSlotEntity entity) {
        return new TimeSlot(
                entity.getId(), entity.getRoom().getId(), entity.getStartsAt(), entity.getEndsAt()
        );
    }

    private TimeSlotEntity toEntity(TimeSlot slot) {
        RoomEntity room = entityManager.getReference(RoomEntity.class, slot.roomId());
        return new TimeSlotEntity(slot.id(), room, slot.startsAt(), slot.endsAt());
    }

    @Override
    public void save(TimeSlot timeSlot) {
        TimeSlotEntity entity = toEntity(timeSlot);
        entityManager.persist(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<TimeSlot> findById(UUID id) {
        return timeSlotJpaRepository.findById(id).map(this::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public List<TimeSlot> findAll() {
        return timeSlotJpaRepository.findAll().stream().map(this::toDomain).toList();
    }

    @Override
    public Page<TimeSlot> findPage(UUID roomId, Instant from, Instant to, int page, int size) {
        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.ASC, "startsAt", "id"));

        long offset = pageable.getOffset();

        if (offset > Integer.MAX_VALUE) {
           long totalElements = timeSlotJpaRepository.countByRoomAndPeriod(roomId, from, to);

            if (offset >= totalElements) {
                return new PageImpl<>(List.of(), pageable, totalElements);
            } else {
                return findPageWithLargeOffset(roomId, null, from, to, pageable, totalElements);
            }
        }

        Page<TimeSlotEntity> result = timeSlotJpaRepository.findPageByRoomAndPeriod(roomId, from, to, pageable);

        return result.map(this::toDomain);
    }

    @Override
    public Page<TimeSlot> findAvailablePage(UUID roomId, Instant now, Instant from, Instant to, int page, int size) {
        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.ASC, "startsAt", "id"));

        long offset = pageable.getOffset();

        if (offset > Integer.MAX_VALUE) {
            long totalElements = timeSlotJpaRepository.countAvailableByRoomAndPeriod(roomId, now, from, to, BookingStatus.ACTIVE);

            if (offset >= totalElements) {
                return new PageImpl<>(List.of(), pageable, totalElements);
            } else {
                return findPageWithLargeOffset(roomId, now, from, to, pageable, totalElements);
            }
        }

        Page<TimeSlotEntity> result = timeSlotJpaRepository.findAvailablePageByRoomAndPeriod(
                roomId, now, from, to, BookingStatus.ACTIVE, pageable
        );

        return result.map(this::toDomain);
    }

    @Override
    public boolean hasSlotStartingAt(UUID roomId, Instant startsAt) {
        return timeSlotJpaRepository.existsByRoom_IdAndStartsAt(roomId, startsAt);
    }

    private Page<TimeSlot> findPageWithLargeOffset(
            UUID roomId, Instant now, Instant from, Instant to, Pageable pageable, long totalElements
    ) {
        List<?> rows;

        if (now == null) {
            String sql = """
                                 SELECT s.*
                                 FROM public.time_slots s
                                 WHERE s.room_id = :roomId
                                 AND s.starts_at >= :from
                                 AND s.starts_at < :to
                                 ORDER BY s.starts_at ASC, s.id ASC
                                 LIMIT :size OFFSET :offset
                            """;
            rows = entityManager.createNativeQuery(sql, TimeSlotEntity.class)
                    .setParameter("roomId", roomId)
                    .setParameter("from", from)
                    .setParameter("to", to)
                    .setParameter("size", pageable.getPageSize())
                    .setParameter("offset", pageable.getOffset())
                    .getResultList();
        } else {
            String sql =
                    """
                                 SELECT s.*
                                 FROM public.time_slots s
                                 WHERE s.room_id = :roomId
                                 AND s.starts_at >= :from
                                 AND s.starts_at < :to
                                 AND s.starts_at > :now
                                 AND NOT EXISTS (
                                 SELECT b.id
                                 FROM public.bookings b
                                 WHERE b.slot_id = s.id
                                 AND b.status = :status
                                 )
                                 ORDER BY s.starts_at ASC, s.id ASC
                                 LIMIT :size OFFSET :offset
                            """;

            rows = entityManager.createNativeQuery(sql, TimeSlotEntity.class)
                    .setParameter("roomId", roomId)
                    .setParameter("from", from)
                    .setParameter("to", to)
                    .setParameter("now", now)
                    .setParameter("status", BookingStatus.ACTIVE.name())
                    .setParameter("size", pageable.getPageSize())
                    .setParameter("offset", pageable.getOffset())
                    .getResultList();
        }
        List<TimeSlot> slots = rows.stream()
                .map(TimeSlotEntity.class::cast)
                .map(this::toDomain)
                .toList();

        return new PageImpl<>(slots, pageable, totalElements);
    }
}
