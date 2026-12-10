package com.learning.booking.repository;

import com.learning.booking.domain.BookingStatus;
import com.learning.booking.dto.BookingResponse;
import org.springframework.data.domain.Page;

import java.util.UUID;

public interface BookingHistoryReader {
    Page<BookingResponse> findHistoryPage(
            UUID userId, BookingStatus status, int page, int size);
}