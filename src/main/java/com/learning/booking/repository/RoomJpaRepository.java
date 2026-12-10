package com.learning.booking.repository;

import com.learning.booking.persistence.entity.RoomEntity;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

public interface RoomJpaRepository extends JpaRepository<RoomEntity, UUID> {
    Page<RoomEntity> findByCapacityGreaterThanEqual(int minCapacity, Pageable pageable);

    long countByCapacityGreaterThanEqual(int minCapacity);
}
