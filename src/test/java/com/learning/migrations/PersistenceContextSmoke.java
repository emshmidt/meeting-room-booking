package com.learning.migrations;

import com.learning.booking.persistence.entity.RoomEntity;
import jakarta.persistence.EntityManager;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.EntityTransaction;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.persistence.autoconfigure.EntityScan;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.context.annotation.Configuration;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(
        classes = PersistenceContextSmoke.Config.class,
        webEnvironment = SpringBootTest.WebEnvironment.NONE,
        properties = "logging.level.org.hibernate.SQL=DEBUG"
)
public class PersistenceContextSmoke {
    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Configuration
    @EnableAutoConfiguration
    @EntityScan(basePackageClasses = RoomEntity.class)
    static class Config {
    }

    @Test
    void findReusesRoomInstanceAndRollbackDiscardsFlushedChange() {
        UUID orionId = UUID.fromString("00000000-0000-0000-0000-000000000001");
        int originalCapacity;

        try (EntityManager em = entityManagerFactory.createEntityManager()) {
            EntityTransaction transaction = em.getTransaction();
            try {
                transaction.begin();

                RoomEntity orion = em.find(RoomEntity.class, orionId);
                assertNotNull(orion);
                RoomEntity second = em.find(RoomEntity.class, orionId);
                assertSame(orion, second);

                originalCapacity = orion.getCapacity();
                int changedCapacity = originalCapacity + 1;
                orion.setCapacity(changedCapacity);
                assertEquals(changedCapacity, second.getCapacity());

                em.flush();
            } finally {
                if (transaction.isActive()) {
                    transaction.rollback();
                }
            }
        }

        try (EntityManager verificationEm = entityManagerFactory.createEntityManager()) {
            RoomEntity reloaded = verificationEm.find(RoomEntity.class, orionId);
            assertNotNull(reloaded);
            assertEquals(originalCapacity, reloaded.getCapacity());

            assertTrue(verificationEm.contains(reloaded));
            verificationEm.clear();
            assertFalse(verificationEm.contains(reloaded));

            RoomEntity afterClear = verificationEm.find(RoomEntity.class, orionId);
            assertNotNull(afterClear);
            assertTrue(verificationEm.contains(afterClear));
            assertNotSame(reloaded, afterClear);
            assertEquals(reloaded.getCapacity(), afterClear.getCapacity());
        }
    }
}
