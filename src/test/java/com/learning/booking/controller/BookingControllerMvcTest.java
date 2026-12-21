package com.learning.booking.controller;

import com.learning.booking.domain.BookingStatus;
import com.learning.booking.dto.BookingResponse;
import com.learning.booking.dto.CreateBookingRequest;
import com.learning.booking.service.BookingService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.UUID;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.*;

@WebMvcTest(BookingController.class)
public class BookingControllerMvcTest {

    @Autowired
    private MockMvc mockMvc;

    @MockitoBean
    private BookingService bookingService;

    @Test
    void shouldReturnCreatedWithBookingLocation() throws Exception {
        UUID slotId = UUID.randomUUID();
        UUID bookingId = UUID.randomUUID();
        Instant startsAt = Instant.parse("2030-01-14T13:00:00Z");

        BookingResponse booking = new BookingResponse(
                bookingId, UUID.randomUUID(), slotId, BookingStatus.ACTIVE,
                startsAt.minusSeconds(3600), UUID.randomUUID(),
                startsAt, startsAt.plusSeconds(3600)
        );

        when(bookingService.createBooking(new CreateBookingRequest(slotId)))
                .thenReturn(booking);

        mockMvc.perform(post("/api/v1/bookings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                        {"slotId": "%s"}
                        """.formatted(slotId)))
                .andExpect(status().isCreated())
                .andExpect(header().string("Location", "/api/v1/bookings/" + bookingId))
                .andExpect(jsonPath("$.id").value(bookingId.toString()))
                .andExpect(jsonPath("$.slotId").value(slotId.toString()));
    }
}
