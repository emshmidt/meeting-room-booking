package com.learning.booking.persistence.entity;

import com.learning.booking.domain.BookingStatus;
import jakarta.persistence.*;

import java.time.Instant;
import java.util.UUID;

@Entity
@Table(name = "bookings", schema = "public")
public class BookingEntity {
    @Id
    private UUID id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "user_id", nullable = false)
    private UserEntity user;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "slot_id", nullable = false)
    private TimeSlotEntity slot;

    @Column(nullable = false)
    @Enumerated(EnumType.STRING)
    private BookingStatus status;

    @Column(name = "created_at", nullable = false, insertable = false, updatable = false)
    private Instant createdAt;

    @Version
    private Long version;

    protected BookingEntity() {}

    public BookingEntity(UUID id, UserEntity user, TimeSlotEntity slot, BookingStatus status) {
        this.id = id;
        this.user = user;
        this.slot = slot;
        this.status = status;
    }

    public UUID getId() {
        return id;
    }

    public BookingStatus getStatus() {
        return status;
    }

    public void setStatus(BookingStatus status) {
        this.status = status;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public UserEntity getUser() {
        return user;
    }

    public TimeSlotEntity getSlot() {
        return slot;
    }
}
