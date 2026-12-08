package com.learning.booking.repository;

import com.learning.booking.domain.TimeSlot;
import com.learning.booking.persistence.entity.RoomEntity;
import com.learning.booking.persistence.entity.TimeSlotEntity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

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
}
