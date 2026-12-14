package com.learning.booking;

import com.learning.booking.dto.BookingResponse;
import com.learning.booking.dto.CreateBookingRequest;
import com.learning.booking.service.BookingService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;

@SpringBootTest(properties = "logging.level.org.hibernate.SQL=DEBUG")
@ActiveProfiles({"postgres", "postgres-dev"})
@Import(BookingRollbackSmoke.Config.class)
public class BookingRollbackSmoke {
    @Autowired
    private BookingRollbackScenario scenario;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void shouldRollback() {
        BookingRollbackException exception = assertThrows(
                BookingRollbackException.class,
                scenario::createBookingThenFail
        );

        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM public.bookings WHERE id = ?",
                Integer.class,
                exception.getBookingId()
        );

        assertEquals(0, count);
    }

    @Test
    void shouldCommit() {
        UUID slotId = UUID.fromString("00000000-0000-0000-0000-000000000006");
        UUID bookingId = scenario.createBookingAndCommit(slotId);

        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM public.bookings WHERE id = ? AND status = 'ACTIVE'",
                Integer.class,
                bookingId
        );

        assertEquals(1, count);
    }


    public static class BookingRollbackScenario {
        private final BookingService bookingService;

        public BookingRollbackScenario(BookingService bookingService) {
            this.bookingService = bookingService;
        }

        @Transactional
        public void createBookingThenFail() {
            UUID id = UUID.fromString("00000000-0000-0000-0000-000000000005");
            CreateBookingRequest request = new CreateBookingRequest(
                    id
            );
            BookingResponse response = bookingService.createBooking(request);

            throw new BookingRollbackException(response.id(), "rollback exception");
        }

        @Transactional
        public UUID createBookingAndCommit(UUID slotId) {
            BookingResponse response = bookingService.createBooking(
                    new CreateBookingRequest(slotId)
            );
            return response.id();
        }
    }

    @TestConfiguration
    public static class Config {
        @Bean
        public BookingRollbackScenario bookingRollbackScenario(BookingService bookingService) {
           return new BookingRollbackScenario(bookingService);
        }
    }

    private static class BookingRollbackException extends RuntimeException {
        private final UUID bookingId;

        BookingRollbackException(UUID bookingId, String message) {
            super(message);
            this.bookingId = bookingId;
        }

        UUID getBookingId() {
            return bookingId;
        }
    }
}
