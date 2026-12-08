package com.learning.booking.persistence.entity;

import jakarta.persistence.*;

import java.util.UUID;

@Entity
@Table(name = "rooms", schema = "public")
public class RoomEntity {

    @Id
    private UUID id;

    @Column(nullable = false)
    private String name;

    @Column(nullable = false)
    private int capacity;

    @Column(name = "has_projector", nullable = false)
    private boolean hasProjector;

    private String description;

    protected RoomEntity() {
    }

    public RoomEntity(UUID id, String name, int capacity, boolean hasProjector, String description) {
        this.id = id;
        this.name = name;
        this.capacity = capacity;
        this.hasProjector = hasProjector;
        this.description = description;
    }

    public int getCapacity() {
        return capacity;
    }

    public void setCapacity(int capacity) {
        this.capacity = capacity;
    }

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public boolean isHasProjector() {
        return hasProjector;
    }

    public String getDescription() {
        return description;
    }
}
