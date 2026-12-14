package com.learning.booking;

import com.learning.booking.service.BookingService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Import;
import org.springframework.context.annotation.Primary;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Clock;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.time.ZoneOffset;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.*;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@SpringBootTest(properties = {
        "app.demo-user=anna",
        "logging.level.org.hibernate.SQL=DEBUG"
})
@AutoConfigureMockMvc
@ActiveProfiles({"postgres", "postgres-dev"})
@Import(BookingTimeBoundarySmoke.Config.class)
public class BookingTimeBoundarySmoke {

    @Autowired
    private MockMvc mockMvc;
    @Autowired
    private JdbcTemplate jdbcTemplate;

    @Test
    void shouldRejectCancellationAtSlotStart() throws Exception {
        String bookingPath = "/api/v1/bookings/3fc1f22a-ba80-459a-b225-3abc37a1778a";

        mockMvc.perform(get(bookingPath))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.userId").value("00000000-0000-0000-0000-000000000001"))
                .andExpect(jsonPath("$.status").value("ACTIVE"))
                .andExpect(jsonPath("$.startsAt").value("2030-01-23T12:00:00Z"));

        mockMvc.perform(delete(bookingPath))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("CANCELLATION_CLOSED"));
    }

    @Test
    void shouldAllowRepeatedCancellationAfterSlotStart() throws Exception {
        UUID bookingId = UUID.fromString("c8cb9859-e969-44ad-a31a-d6faeb527d83");
        String path = "/api/v1/bookings/" + bookingId;

        mockMvc.perform(get(path))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("CANCELLED"))
                .andExpect(jsonPath("$.startsAt").value("2030-01-23T11:00:00Z"));

        var before = jdbcTemplate.queryForMap(
                "SELECT status, created_at, version FROM public.bookings WHERE id = ?",
                bookingId
        );

        mockMvc.perform(delete(path))
                .andExpect(status().isNoContent())
                .andExpect(content().string(""));

        var after = jdbcTemplate.queryForMap(
                "SELECT status, created_at, version FROM public.bookings WHERE id = ?",
                bookingId
        );
        assertEquals(before, after);
    }

    @Test
    void shouldRejectBookingAtSlotStart() throws Exception {
        UUID slotId = UUID.fromString("b6fbef6b-1a73-4d66-bcfd-93e78e241bd0");

        var startsAt = jdbcTemplate.queryForObject(
                "SELECT starts_at FROM public.time_slots WHERE id = ?",
                OffsetDateTime.class,
                slotId
        );
        assertEquals(Instant.parse("2030-01-23T12:00:00Z"), startsAt.toInstant());

        String countBookings = "SELECT COUNT(*) FROM public.bookings WHERE slot_id = ?";
        assertEquals(0L, jdbcTemplate.queryForObject(countBookings, Long.class, slotId));

        mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                            {"slotId":"%s"}
                            """.formatted(slotId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SLOT_ALREADY_STARTED"));

        assertEquals(0L, jdbcTemplate.queryForObject(countBookings, Long.class, slotId));
    }

    @TestConfiguration
    public static class Config {
        @Bean
        @Primary
        Clock fixedTestClock() {
            return Clock.fixed(Instant.parse("2030-01-23T12:00:00Z"), ZoneOffset.UTC);
        }
    }
}
