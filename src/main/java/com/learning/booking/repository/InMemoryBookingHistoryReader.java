package com.learning.booking.repository;

import com.learning.booking.domain.BookingStatus;
import com.learning.booking.domain.TimeSlot;
import com.learning.booking.dto.BookingResponse;
import com.learning.booking.exception.BookingSlotMissingException;
import org.springframework.context.annotation.Profile;
import org.springframework.data.domain.Page;
import org.springframework.stereotype.Component;

import java.util.UUID;

@Component
@Profile("memory")
public class InMemoryBookingHistoryReader implements  BookingHistoryReader {

    private final BookingRepository bookingRepository;
    private final TimeSlotRepository timeSlotRepository;

    public InMemoryBookingHistoryReader(BookingRepository bookingRepository, TimeSlotRepository timeSlotRepository) {
        this.bookingRepository = bookingRepository;
        this.timeSlotRepository = timeSlotRepository;
    }


    @Override
    public Page<BookingResponse> findHistoryPage(UUID userId, BookingStatus status, int page, int size) {
        return bookingRepository.findPage(userId, status, page, size).map(
                booking ->  {
                    TimeSlot slot = timeSlotRepository.findById(booking.slotId()).orElseThrow(
                            () -> new BookingSlotMissingException("Slot not found with id " + booking.slotId())
                    );
                    return new BookingResponse(
                            booking.id(), booking.userId(), booking.slotId(),
                            booking.status(), booking.createdAt(),
                            slot.roomId(), slot.startsAt(), slot.endsAt()

                    );
                }
        );
    }
}
