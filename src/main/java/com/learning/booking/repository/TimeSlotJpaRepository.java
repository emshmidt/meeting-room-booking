package com.learning.booking.repository;

import com.learning.booking.domain.BookingStatus;
import com.learning.booking.persistence.entity.TimeSlotEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.data.repository.query.Param;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

public interface TimeSlotJpaRepository extends JpaRepository<TimeSlotEntity, UUID> {
    @Query("""
        select s
        from TimeSlotEntity s
        where s.room.id = :roomId
          and s.startsAt >= :fromInclusive
          and s.startsAt < :toExclusive
        """)
    Page<TimeSlotEntity> findPageByRoomAndPeriod(
            @Param("roomId") UUID roomId,
            @Param("fromInclusive") Instant fromInclusive,
            @Param("toExclusive") Instant toExclusive,
            Pageable pageable);

    @Query("""
        select s
        from TimeSlotEntity s
        where s.room.id = :roomId
          and s.startsAt >= :fromInclusive
          and s.startsAt < :toExclusive
          and s.startsAt > :now
          and not exists (
                       select b.id
                       from BookingEntity b
                       where b.slot.id = s.id
                         and b.status = :activeStatus
                   )
        """)
    Page<TimeSlotEntity> findAvailablePageByRoomAndPeriod(
            @Param("roomId") UUID roomId,
            @Param("now") Instant now,
            @Param("fromInclusive") Instant fromInclusive,
            @Param("toExclusive") Instant toExclusive,
            @Param("activeStatus") BookingStatus activeStatus,
            Pageable pageable);

    @Query("""
        select count(s)
        from TimeSlotEntity s
        where s.room.id = :roomId
          and s.startsAt >= :fromInclusive
          and s.startsAt < :toExclusive
        """)
    long countByRoomAndPeriod(
            @Param("roomId") UUID roomId,
            @Param("fromInclusive") Instant fromInclusive,
            @Param("toExclusive") Instant toExclusive);

    @Query("""
        select count(s)
        from TimeSlotEntity s
        where s.room.id = :roomId
          and s.startsAt >= :fromInclusive
          and s.startsAt < :toExclusive
          and s.startsAt > :now
          and not exists (
                       select b.id
                       from BookingEntity b
                       where b.slot.id = s.id
                         and b.status = :activeStatus
                   )
        """)
    long countAvailableByRoomAndPeriod(
            @Param("roomId") UUID roomId,
            @Param("now") Instant now,
            @Param("fromInclusive") Instant fromInclusive,
            @Param("toExclusive") Instant toExclusive,
            @Param("activeStatus") BookingStatus activeStatus);

    boolean existsByRoom_IdAndStartsAt(UUID roomId, Instant startsAt);
}
