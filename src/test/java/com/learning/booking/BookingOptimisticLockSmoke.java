package com.learning.booking;

import com.learning.booking.domain.BookingStatus;
import com.learning.booking.persistence.entity.BookingEntity;
import jakarta.persistence.EntityManagerFactory;
import jakarta.persistence.OptimisticLockException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.test.context.ActiveProfiles;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = "logging.level.org.hibernate.SQL=DEBUG")
@ActiveProfiles({"postgres", "postgres-dev"})
public class BookingOptimisticLockSmoke {
    @Autowired
    private EntityManagerFactory entityManagerFactory;

    @Test
    void rejectsUpdateWithStaleBookingVersion() {
        String bookingIdParam = System.getProperty("bookingId");
        assertNotNull(bookingIdParam, "Передай UUID проверочной брони через -DbookingId");
        UUID bookingId = UUID.fromString(bookingIdParam);

        var persistenceUnitUtil = entityManagerFactory.getPersistenceUnitUtil();
        long initialVersion;

        try (var first = entityManagerFactory.createEntityManager();
             var second = entityManagerFactory.createEntityManager()) {
            var firstTx = first.getTransaction();
            var secondTx = second.getTransaction();

            try {
                firstTx.begin();
                secondTx.begin();

                BookingEntity firstBooking = first.find(BookingEntity.class, bookingId);
                BookingEntity staleBooking = second.find(BookingEntity.class, bookingId);

                assertNotNull(firstBooking);
                assertNotNull(staleBooking);
                assertEquals(BookingStatus.ACTIVE, firstBooking.getStatus());
                assertEquals(BookingStatus.ACTIVE, staleBooking.getStatus());

                initialVersion = (Long) persistenceUnitUtil.getVersion(firstBooking);
                long staleVersion = (Long) persistenceUnitUtil.getVersion(staleBooking);
                assertEquals(initialVersion, staleVersion);

                firstBooking.setStatus(BookingStatus.CANCELLED);
                firstTx.commit();

                staleBooking.setStatus(BookingStatus.CANCELLED);
                assertThrows(OptimisticLockException.class, second::flush);
            } finally {
                if (secondTx.isActive()) {
                    secondTx.rollback();
                }
                if (firstTx.isActive()) {
                    firstTx.rollback();
                }
            }
        }

        try (var verification = entityManagerFactory.createEntityManager()) {
            BookingEntity saved = verification.find(BookingEntity.class, bookingId);

            assertNotNull(saved);
            assertEquals(BookingStatus.CANCELLED, saved.getStatus());
            long savedVersion = (Long) persistenceUnitUtil.getVersion(saved);
            assertEquals(initialVersion + 1, savedVersion);
        }
    }
}
