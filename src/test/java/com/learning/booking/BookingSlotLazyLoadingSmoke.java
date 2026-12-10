package com.learning.booking;

import com.learning.booking.persistence.entity.BookingEntity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.PersistenceContext;
import org.junit.jupiter.api.Test;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertNotNull;

@SpringBootTest(properties = "logging.level.org.hibernate.SQL=DEBUG")
@ActiveProfiles({"postgres", "postgres-dev"})
@Transactional
class BookingSlotLazyLoadingSmoke {

    @PersistenceContext
    private EntityManager entityManager;

    @Test
    void loadsSlotWhenReadingStartsAt() {

        System.out.println("=== Загружаем брони ===");

        var first = entityManager.find(BookingEntity.class,
                UUID.fromString("00000000-0000-0000-0000-000000000001"));
        var second = entityManager.find(BookingEntity.class,
                UUID.fromString("00000000-0000-0000-0000-000000000002"));

        assertNotNull(first);
        assertNotNull(second);

        System.out.println("=== Брони загружены ===");

        System.out.println("=== Читаем ID слотов ===");
        System.out.println(first.getSlot().getId());
        System.out.println(second.getSlot().getId());

        System.out.println("=== Читаем время начала ===");
        System.out.println(first.getSlot().getStartsAt());
        System.out.println(second.getSlot().getStartsAt());

        System.out.println("=== Повторно читаем время первого слота ===");
        System.out.println(first.getSlot().getStartsAt());
    }
}