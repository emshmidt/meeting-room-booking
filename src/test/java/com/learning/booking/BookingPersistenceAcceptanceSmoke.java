package com.learning.booking;

import com.learning.booking.domain.BookingStatus;
import com.learning.booking.domain.TimeSlot;
import com.learning.booking.dto.BookingResponse;
import com.learning.booking.dto.CreateBookingRequest;
import com.learning.booking.dto.PageResponse;
import com.learning.booking.service.BookingService;
import org.junit.jupiter.api.Test;
import org.postgresql.util.PSQLException;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.transaction.PlatformTransactionManager;
import org.springframework.transaction.support.TransactionTemplate;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.*;

@SpringBootTest(properties = {
        "app.demo-user=anna",
        "logging.level.org.hibernate.SQL=DEBUG"
})
@ActiveProfiles({"postgres", "postgres-dev"})
public class BookingPersistenceAcceptanceSmoke {
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Autowired
    private BookingService bookingService;

    @Autowired
    private PlatformTransactionManager transactionManager;


    @Test
    void persistsBookingAndRejectsSecondActiveBookingForSameSlot() {
        UUID slotId = UUID.fromString("44aba240-5543-4acb-9e10-ae9653b154e5");

        BookingResponse response = bookingService.createBooking(new CreateBookingRequest(slotId));

        record SavedBooking(UUID id, Instant createdAt) {}
        UUID conflictingBookingId = UUID.randomUUID();

        try {
            SavedBooking saved = jdbcTemplate.queryForObject(
                    "SELECT id, created_at FROM public.bookings WHERE id = ?",
                    (rs, rowNum) -> new SavedBooking(
                            rs.getObject("id", UUID.class),
                            rs.getObject("created_at", OffsetDateTime.class).toInstant()
                    ),
                    response.id()
            );

            assertEquals(response.id(), saved.id());
            assertEquals(response.createdAt(), saved.createdAt());

            var transactionTemplate = new TransactionTemplate(transactionManager);

            var failure = assertThrows(DataIntegrityViolationException.class,
                    () -> transactionTemplate.executeWithoutResult(transaction ->
                            jdbcTemplate.update("""
                                    INSERT INTO public.bookings (id, user_id, slot_id, status)
                                    VALUES (?, ?, ?, 'ACTIVE')
                                    """, conflictingBookingId, response.userId(), slotId)));

            var postgresError = assertInstanceOf(
                    PSQLException.class, failure.getMostSpecificCause());

            assertEquals("23505", postgresError.getSQLState());
            assertEquals("bookings_one_active_per_slot_idx",
                    postgresError.getServerErrorMessage().getConstraint());


            List<UUID> activeBookings = jdbcTemplate.queryForList(
                    "SELECT id FROM public.bookings WHERE status = 'ACTIVE' AND slot_id = ?",
                    UUID.class,
                    slotId
            );

            assertEquals(List.of(response.id()), activeBookings);
        } finally {
            jdbcTemplate.update("""
            DELETE FROM public.bookings
            WHERE slot_id = ? AND id IN (?, ?)
            """, slotId, response.id(), conflictingBookingId);
        }
    }

    @Test
    void filtersCancelledHistoryAndPreservesTotalOnEmptyPage() {
        UUID userId = UUID.fromString("00000000-0000-0000-0000-000000000001");

        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM public.bookings WHERE user_id = ? AND status = 'CANCELLED'",
                Integer.class,
                userId
        );

        UUID firstId = jdbcTemplate.queryForObject(
                "SELECT id FROM public.bookings WHERE user_id = ? AND status = 'CANCELLED' ORDER BY created_at DESC, id DESC LIMIT 1",
                UUID.class,
                userId
        );

        PageResponse<BookingResponse> response = bookingService.getPage(BookingStatus.CANCELLED, 0, 1);

        assertEquals(
                List.of(firstId),
                response.items().stream().map(BookingResponse::id).toList()
        );
        assertEquals(BookingStatus.CANCELLED, response.items().getFirst().status());
        assertEquals(count.longValue(), response.totalElements());


        PageResponse<BookingResponse> response2 = bookingService.getPage(BookingStatus.CANCELLED, count, 1);

        assertEquals(List.of(), response2.items());
        assertEquals(count.longValue(), response2.totalElements());
    }



}
