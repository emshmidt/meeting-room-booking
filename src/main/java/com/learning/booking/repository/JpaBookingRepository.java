package com.learning.booking.repository;

import com.learning.booking.domain.Booking;
import com.learning.booking.domain.BookingStatus;
import com.learning.booking.dto.BookingResponse;
import com.learning.booking.exception.BookingNotFoundException;
import com.learning.booking.persistence.entity.BookingEntity;
import com.learning.booking.persistence.entity.TimeSlotEntity;
import com.learning.booking.persistence.entity.UserEntity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.hibernate.Session;
import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.*;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;

@Repository
@Profile("postgres")
public class JpaBookingRepository implements BookingRepository, BookingHistoryReader {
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

    @Override
    public Set<UUID> findActiveSlotIds(List<UUID> slotIds) {
        return Set.copyOf(bookingJpaRepository.findSlotIdsByStatus(slotIds, BookingStatus.ACTIVE));
    }

    @Override
    public Page<Booking> findPage(UUID userId, BookingStatus status, int page, int size) {
        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt", "id"));

        long offset = pageable.getOffset();
        long totalElements;

        if (offset > Integer.MAX_VALUE) {
            if (status == null) {
                totalElements = bookingJpaRepository.countByUser_Id(userId);
            } else {
                totalElements = bookingJpaRepository.countByUser_IdAndStatus(userId, status);
            }

            if (offset >= totalElements) {
                return new PageImpl<>(List.of(), pageable, totalElements);
            } else {
                return findPageWithLargeOffset(userId, status, pageable, totalElements);
            }
        }


        Page<BookingEntity> result;

        if (status == null) {
            result = bookingJpaRepository.findByUser_Id(userId, pageable);
        } else {
            result = bookingJpaRepository.findByUser_IdAndStatus(userId, status, pageable);
        }

        return result.map(this::toDomain);
    }

    @Override
    public boolean hasActiveBookingForSlot(UUID slotId) {
        return bookingJpaRepository.existsBySlot_IdAndStatus(slotId, BookingStatus.ACTIVE);
    }

    @Override
    public Optional<Booking> findForUpdateById(UUID id) {
        return bookingJpaRepository.findForUpdateById(id).map(this::toDomain);
    }

    private Page<Booking> findPageWithLargeOffset(
            UUID userId, BookingStatus status, Pageable pageable, long totalElements) {
        List<?> rows;

        if (status == null) {
            String sql = """
                                 SELECT b.*
                                 FROM public.bookings b
                                 WHERE b.user_id = :userId
                                 ORDER BY b.created_at DESC, b.id DESC
                                 LIMIT :size OFFSET :offset
                            """;
            rows = entityManager.createNativeQuery(sql, BookingEntity.class)
                    .setParameter("userId", userId)
                    .setParameter("size", pageable.getPageSize())
                    .setParameter("offset", pageable.getOffset())
                    .getResultList();
        } else {
            String sql =
                    """
                                 SELECT b.*
                                 FROM public.bookings b
                                 WHERE b.user_id = :userId AND b.status = :status
                                 ORDER BY b.created_at DESC, b.id DESC
                                 LIMIT :size OFFSET :offset
                            """;

            rows = entityManager.createNativeQuery(sql, BookingEntity.class)
                    .setParameter("userId", userId)
                    .setParameter("status", status.name())
                    .setParameter("size", pageable.getPageSize())
                    .setParameter("offset", pageable.getOffset())
                    .getResultList();
        }
        List<Booking> bookings = rows.stream()
                .map(BookingEntity.class::cast)
                .map(this::toDomain)
                .toList();

        return new PageImpl<>(bookings, pageable, totalElements);
    }


    @Override
    public Page<BookingResponse> findHistoryPage(UUID userId, BookingStatus status, int page, int size) {
        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt", "id"));

        long offset = pageable.getOffset();
        long totalElements;

        if (offset > Integer.MAX_VALUE) {
            if (status == null) {
                totalElements = bookingJpaRepository.countByUser_Id(userId);
            } else {
                totalElements = bookingJpaRepository.countByUser_IdAndStatus(userId, status);
            }

            if (offset >= totalElements) {
                return new PageImpl<>(List.of(), pageable, totalElements);
            } else {
                return findHistoryPageWithLargeOffset(userId, status, pageable, totalElements);
            }
        }

        if (status == null) {
            return bookingJpaRepository.findHistoryByUser(userId, pageable);
        }
        return bookingJpaRepository.findHistoryByUserAndStatus(userId, status, pageable);
    }

    private Page<BookingResponse> findHistoryPageWithLargeOffset(UUID userId, BookingStatus status, Pageable pageable, long totalElements) {
        List<Object[]> rows;

        if (status == null) {
            String sql = """
                                 SELECT b.id, b.user_id, b.slot_id, b.status, b.created_at,
                                        s.room_id, s.starts_at, s.ends_at
                                 FROM public.bookings b
                                 JOIN public.time_slots s ON b.slot_id = s.id
                                 WHERE b.user_id = :userId
                                 ORDER BY b.created_at DESC, b.id DESC
                                 LIMIT :size OFFSET :offset
                            """;
            var query = entityManager.unwrap(Session.class)
                    .createNativeQuery(sql, Object[].class)
                    .addScalar("id", UUID.class)
                    .addScalar("user_id", UUID.class)
                    .addScalar("slot_id", UUID.class)
                    .addScalar("status", String.class)
                    .addScalar("created_at", Instant.class)
                    .addScalar("room_id", UUID.class)
                    .addScalar("starts_at", Instant.class)
                    .addScalar("ends_at", Instant.class);
            rows = query
                    .setParameter("userId", userId)
                    .setParameter("size", pageable.getPageSize())
                    .setParameter("offset", pageable.getOffset())
                    .getResultList();
        } else {
            String sql =
                    """
                                 SELECT b.id, b.user_id, b.slot_id, b.status, b.created_at,
                                        s.room_id, s.starts_at, s.ends_at
                                 FROM public.bookings b
                                 JOIN public.time_slots s ON b.slot_id = s.id
                                 WHERE b.user_id = :userId AND b.status = :status
                                 ORDER BY b.created_at DESC, b.id DESC
                                 LIMIT :size OFFSET :offset
                            """;

            var query = entityManager.unwrap(Session.class)
                    .createNativeQuery(sql, Object[].class)
                    .addScalar("id", UUID.class)
                    .addScalar("user_id", UUID.class)
                    .addScalar("slot_id", UUID.class)
                    .addScalar("status", String.class)
                    .addScalar("created_at", Instant.class)
                    .addScalar("room_id", UUID.class)
                    .addScalar("starts_at", Instant.class)
                    .addScalar("ends_at", Instant.class);
            rows = query
                    .setParameter("userId", userId)
                    .setParameter("status", status.name())
                    .setParameter("size", pageable.getPageSize())
                    .setParameter("offset", pageable.getOffset())
                    .getResultList();
        }
        List<BookingResponse> bookingResponses = rows.stream()
                .map(row -> new BookingResponse(
                        (UUID) row[0],
                        (UUID) row[1],
                        (UUID) row[2],
                        BookingStatus.valueOf((String) row[3]),
                        (Instant) row[4],
                        (UUID) row[5],
                        (Instant) row[6],
                        (Instant) row[7]
                ))
                .toList();

        return new PageImpl<>(bookingResponses, pageable, totalElements);
    }
}
