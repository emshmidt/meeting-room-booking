package com.learning.booking.persistence.entity;

import com.learning.booking.domain.Role;
import jakarta.persistence.*;

import java.util.UUID;

@Entity
@Table(name = "users", schema = "public")
public class UserEntity {
    @Id
    private UUID id;

    @Column(nullable = false)
    private String name;

    @Column(unique = true, nullable = false)
    private String email;

    @Column(nullable = false)
    @Enumerated(EnumType.STRING)
    private Role role;

    protected UserEntity() {}

    public UUID getId() {
        return id;
    }

    public String getName() {
        return name;
    }

    public String getEmail() {
        return email;
    }

    public Role getRole() {
        return role;
    }
}
