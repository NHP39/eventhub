package com.eventbooking.service;

import com.eventbooking.repository.BookingRepository;
import lombok.extern.slf4j.Slf4j;
import org.springframework.data.domain.PageRequest;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

@Component
@Slf4j
public class BookingExpiryJob {
    private final BookingRepository bookings;
    private final BookingLifecycle lifecycle;

    public BookingExpiryJob(BookingRepository bookings, BookingLifecycle lifecycle) {
        this.bookings = bookings;
        this.lifecycle = lifecycle;
    }

    @Scheduled(fixedDelay = 30_000, initialDelay = 30_000)
    public void releaseExpired() {
        for (Long id : bookings.findExpiredPendingIds(EventRules.now(), PageRequest.of(0, 100))) {
            try {
                lifecycle.expire(id);
            } catch (RuntimeException error) {
                log.error("Không thể giải phóng vé của đơn {}", id, error);
            }
        }
    }
}
