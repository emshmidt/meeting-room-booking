package com.learning.booking.repository;

import com.learning.booking.domain.BookingStatus;
import com.learning.booking.dto.BookingResponse;
import com.learning.booking.persistence.entity.BookingEntity;
import jakarta.persistence.LockModeType;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Lock;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

public interface BookingJpaRepository extends JpaRepository<BookingEntity, UUID> {
    @Query("""
        select b.slot.id
        from BookingEntity b
        where b.slot.id in :slotIds
          and b.status = :status
        """)
    List<UUID> findSlotIdsByStatus(
            @Param("slotIds") List<UUID> slotIds,
            @Param("status") BookingStatus status);

    Page<BookingEntity> findByUser_Id (UUID userId, Pageable pageable);
    Page<BookingEntity> findByUser_IdAndStatus (UUID userId, BookingStatus status, Pageable pageable);

    long countByUser_Id(UUID userId);
    long countByUser_IdAndStatus(UUID userId, BookingStatus status);

    @Query(
        value = """
        select new com.learning.booking.dto.BookingResponse(b.id, b.user.id, s.id, b.status, b.createdAt, s.room.id, s.startsAt, s.endsAt)
        from BookingEntity b
        join b.slot s
        where b.user.id = :userId and b.status = :status
        """,
        countQuery = """
        select count(b)
        from BookingEntity b
        where b.user.id = :userId and b.status = :status
        """)
    Page<BookingResponse> findHistoryByUserAndStatus(
            @Param("userId") UUID userId,
            @Param("status") BookingStatus status,
            Pageable pageable);

    @Query(
            value = """
        select new com.learning.booking.dto.BookingResponse(b.id, b.user.id, s.id, b.status, b.createdAt, s.room.id, s.startsAt, s.endsAt)
        from BookingEntity b
        join b.slot s
        where b.user.id = :userId
        """,
            countQuery = """
        select count(b)
        from BookingEntity b
        where b.user.id = :userId
        """)
    Page<BookingResponse> findHistoryByUser(
            @Param("userId") UUID userId,
            Pageable pageable);

    boolean existsBySlot_IdAndStatus(UUID slotId, BookingStatus status);

    @Lock(LockModeType.PESSIMISTIC_WRITE)
    Optional<BookingEntity> findForUpdateById(UUID id);
}

