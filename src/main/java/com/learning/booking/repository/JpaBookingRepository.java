package com.learning.booking.repository;

import com.learning.booking.domain.Booking;
import com.learning.booking.domain.BookingStatus;
import com.learning.booking.exception.BookingNotFoundException;
import com.learning.booking.persistence.entity.BookingEntity;
import com.learning.booking.persistence.entity.TimeSlotEntity;
import com.learning.booking.persistence.entity.UserEntity;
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
public class JpaBookingRepository implements BookingRepository {
    private final BookingJpaRepository  bookingJpaRepository;
    @PersistenceContext
    private EntityManager entityManager;

    public JpaBookingRepository(BookingJpaRepository bookingJpaRepository) {
        this.bookingJpaRepository = bookingJpaRepository;
    }

    private Booking toDomain(BookingEntity entity) {
        return new Booking(
                entity.getId(), entity.getUser().getId(),
                entity.getSlot().getId(), entity.getStatus(), entity.getCreatedAt()
        );
    }

    private BookingEntity toEntity(Booking booking) {
        UserEntity user = entityManager.getReference(UserEntity.class, booking.userId());
        TimeSlotEntity timeSlot = entityManager.getReference(TimeSlotEntity.class, booking.slotId());

        return new BookingEntity(booking.id(), user, timeSlot, booking.status());
    }

    @Override
    public Booking save(Booking booking) {
        BookingEntity entity = toEntity(booking);
        entityManager.persist(entity);
        entityManager.flush();
        entityManager.refresh(entity);

        return toDomain(entity);
    }

    @Override
    @Transactional(readOnly = true)
    public Optional<Booking> findById(UUID id) {
        return bookingJpaRepository.findById(id).map(this::toDomain);
    }

    @Override
    @Transactional(readOnly = true)
    public List<Booking> findAll() {
        return bookingJpaRepository.findAll().stream().map(this::toDomain).toList();
    }

    @Override
    public void updateStatus(UUID bookingId, BookingStatus status) {
        BookingEntity entity = bookingJpaRepository.findById(bookingId)
                .orElseThrow(() -> new BookingNotFoundException("Booking not found"));
        entity.setStatus(status);
    }
}
