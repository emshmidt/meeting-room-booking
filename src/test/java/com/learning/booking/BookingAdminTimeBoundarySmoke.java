package com.learning.booking;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

@SpringBootTest(properties = {
        "app.demo-user=vera",
        "logging.level.org.hibernate.SQL=DEBUG"
})
@AutoConfigureMockMvc
@ActiveProfiles({"postgres", "postgres-dev"})
@Import(BookingTimeBoundarySmoke.Config.class)
public class BookingAdminTimeBoundarySmoke {
    @Autowired
    private MockMvc mockMvc;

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
}
