package com.learning.booking;

import com.learning.booking.config.CurrentUserProvider;
import com.learning.booking.domain.Booking;
import com.learning.booking.domain.BookingStatus;
import com.learning.booking.domain.Role;
import com.learning.booking.domain.User;
import com.learning.booking.dto.BookingResponse;
import com.learning.booking.dto.CreateBookingRequest;
import com.learning.booking.service.BookingService;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.postgresql.util.PSQLException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(webEnvironment = SpringBootTest.WebEnvironment.NONE)
@ActiveProfiles("postgres")
@Import({PostgresTestConfiguration.class, BookingPersistenceIT.BookingPersistenceTestConfig.class})
public class BookingPersistenceIT {
    @Autowired
    private BookingService bookingService;

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private PlatformTransactionManager transactionManager;

    @Autowired
    private TestCurrentUserProvider testCurrentUserProvider;

    private UUID userId;
    private UUID roomId;
    private UUID slotId;

    @BeforeEach
    public void setup() {
        userId = UUID.randomUUID();
        roomId = UUID.randomUUID();
        slotId = UUID.randomUUID();

        String email = userId.toString();

        jdbc.update(
                "INSERT INTO users (id, name, email, role) VALUES (?, ?, ?, ?)",
                userId, "Anna", email, Role.USER.name()
        );
        jdbc.update(
                "INSERT INTO rooms (id, name, capacity, has_projector, description) VALUES (?, ?, ?, ?, ?)",
                roomId, "Orion", 8, false, ""
        );
        jdbc.update(
                "INSERT INTO time_slots (id, room_id, starts_at, ends_at) VALUES (?, ?, ?, ?)",
                slotId, roomId, OffsetDateTime.parse("2030-01-01T11:00:00Z"), OffsetDateTime.parse("2030-01-01T12:00:00Z")
        );
        testCurrentUserProvider.setUser(new User(userId, "Anna", email, Role.USER));
    }

    @AfterEach
    public void cleanup() {
        jdbc.update("DELETE FROM bookings WHERE slot_id = ?", slotId);
        jdbc.update("DELETE FROM time_slots WHERE id = ?", slotId);
        jdbc.update("DELETE FROM rooms WHERE id = ?", roomId);
        jdbc.update("DELETE FROM users WHERE id = ?", userId);
    }

    @Test
    void shouldPersistActiveBookingAfterCommit() {
        BookingResponse response = bookingService.createBooking(new CreateBookingRequest(slotId));
        Booking booking = jdbc.queryForObject(
                "SELECT id, user_id, slot_id, status, created_at " +
                        "FROM bookings WHERE id = ?",
                (rs, rowNum) ->
                        new Booking(
                                rs.getObject("id", UUID.class),
                                rs.getObject("user_id", UUID.class),
                                rs.getObject("slot_id", UUID.class),
                                BookingStatus.valueOf(rs.getObject("status", String.class)),
                                rs.getObject("created_at", OffsetDateTime.class).toInstant()),
                response.id()
        );

        assertEquals(userId, booking.userId());
        assertEquals(slotId, booking.slotId());
        assertEquals(BookingStatus.ACTIVE, booking.status());
        assertEquals(response.createdAt(), booking.createdAt());
    }

    @Test
    void shouldRollbackBookingAfterSuccessfulInsert() {
        TransactionTemplate transactionTemplate = new TransactionTemplate(transactionManager);
        BookingException exception = assertThrows(BookingException.class,
                () ->transactionTemplate.executeWithoutResult(transactionStatus -> {
                    BookingResponse response = bookingService.createBooking(new CreateBookingRequest(slotId));
                    throw new BookingException(response.id(), "rollback exception");
                }));

        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM public.bookings WHERE id = ?",
                Integer.class,
                exception.getBookingId()
        );

        assertEquals(0, count);

        Integer count2 = jdbc.queryForObject(
                "SELECT COUNT(*) FROM public.bookings WHERE status = 'ACTIVE' AND slot_id = ?",
                Integer.class,
                slotId
        );

        assertEquals(0, count2);
    }

    @Test
    void shouldRejectSecondActiveBookingForSameSlot() {
        TransactionTemplate transactionTemplate = new TransactionTemplate(transactionManager);
        BookingResponse response = bookingService.createBooking(new CreateBookingRequest(slotId));
        UUID firstId = response.id();
        UUID secondId = UUID.randomUUID();

        DataIntegrityViolationException exception = assertThrows(DataIntegrityViolationException.class,
                () -> transactionTemplate.executeWithoutResult(transactionStatus -> {
                    jdbc.update(
                            "INSERT INTO bookings (id, user_id, slot_id, status) VALUES (?, ?, ?, ?)",
                            secondId, userId, slotId, "ACTIVE"
                    );
                }
        ));

        PSQLException detailedException =
                assertInstanceOf(PSQLException.class, exception.getMostSpecificCause());

        assertEquals("23505", detailedException.getSQLState());
        assertEquals("bookings_one_active_per_slot_idx", detailedException.getServerErrorMessage().getConstraint());

        Long count = jdbc.queryForObject(
                "SELECT count(*) FILTER (WHERE status = 'ACTIVE') AS active_count " +
                        "FROM public.bookings WHERE slot_id = ?", Long.class, slotId
        );
        assertEquals(1L, count);

        List<UUID> activeBookingIds = jdbc.queryForList(
                "SELECT id FROM bookings WHERE slot_id = ? AND status = 'ACTIVE'",
                UUID.class, slotId
        );
        assertEquals(List.of(firstId), activeBookingIds);
    }

    @TestConfiguration(proxyBeanMethods = false)
    public static class BookingPersistenceTestConfig {
        @Bean
        @Primary
        public Clock fixedTestClock() {
            return Clock.fixed(Instant.parse("2030-01-01T10:00:00Z"), ZoneOffset.UTC);
        }

        @Bean
        @Primary
        public TestCurrentUserProvider testCurrentUserProvider() {
           return new TestCurrentUserProvider();
        }
    }

    public static class TestCurrentUserProvider implements CurrentUserProvider {
        private User user;

        public void setUser(User user) {
            this.user = user;
        }

        @Override
        public User getCurrentUser() {
            return user;
        }
    }

    private static class BookingException extends RuntimeException {
        private final UUID bookingId;

        BookingException(UUID bookingId, String message) {
            super(message);
            this.bookingId = bookingId;
        }

        UUID getBookingId() {
            return bookingId;
        }
    }
}
