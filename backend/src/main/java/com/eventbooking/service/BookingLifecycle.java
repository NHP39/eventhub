package com.eventbooking.service;

import com.eventbooking.entity.Booking;
import com.eventbooking.entity.BookingDetail;
import com.eventbooking.entity.enums.BookingStatus;
import com.eventbooking.entity.enums.EventStatus;
import com.eventbooking.repository.BookingRepository;
import com.eventbooking.repository.EventRepository;
import com.eventbooking.repository.TicketCategoryRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.Map;
import java.util.TreeMap;
import java.util.UUID;
import java.util.stream.Collectors;
import java.util.stream.IntStream;

@Service
public class BookingLifecycle {
    private final BookingRepository bookings;
    private final EventRepository events;
    private final TicketCategoryRepository categories;

    public BookingLifecycle(BookingRepository bookings, EventRepository events, TicketCategoryRepository categories) {
        this.bookings = bookings;
        this.events = events;
        this.categories = categories;
    }

    public Booking lock(Long id) {
        if (bookings.findEventId(id).flatMap(events::findByIdForUpdate).isEmpty()) return null;
        return bookings.findByIdForUpdate(id).orElse(null);
    }

    public static LocalDateTime deadline(LocalDateTime createdAt, LocalDateTime eventStart) {
        LocalDateTime holdUntil = createdAt.plusMinutes(15);
        return holdUntil.isBefore(eventStart) ? holdUntil : eventStart;
    }

    public static boolean canPay(Booking booking, LocalDateTime now) {
        return booking.getStatus() == BookingStatus.PENDING && booking.getEvent().getStatus() == EventStatus.PUBLISHED
                && now.isBefore(booking.getEvent().getStartTime())
                && now.isBefore(booking.getExpiresAt() != null ? booking.getExpiresAt()
                        : deadline(booking.getBookingDate(), booking.getEvent().getStartTime()));
    }

    public static void issueQr(Booking booking) {
        if (booking.getQrSecretToken() != null) return;
        booking.setQrSecretToken(IntStream.range(0, booking.getTotalTickets())
                .mapToObj(i -> UUID.randomUUID().toString()).collect(Collectors.joining(",")));
    }

    public void release(Booking booking, BookingStatus next) {
        if (booking.getStatus() != BookingStatus.PENDING) return;
        Map<Long, Integer> quantities = booking.getBookingDetails().stream().collect(Collectors.groupingBy(
                detail -> detail.getTicketCategory().getId(), TreeMap::new, Collectors.summingInt(BookingDetail::getQuantity)));
        for (var item : quantities.entrySet()) {
            var category = categories.findByIdForUpdate(item.getKey()).orElseThrow();
            if (category.getSoldQuantity() < item.getValue()) {
                throw new IllegalStateException("Tồn kho không khớp số vé đang giữ của đơn " + booking.getId());
            }
            category.setSoldQuantity(category.getSoldQuantity() - item.getValue());
            category.setRemainingQuantity(category.getRemainingQuantity() + item.getValue());
        }
        booking.setStatus(next);
    }

    @Transactional
    public void expire(Long id) {
        Booking booking = lock(id);
        if (booking != null && booking.getStatus() == BookingStatus.PENDING && !canPay(booking, EventRules.now())) {
            release(booking, BookingStatus.EXPIRED);
        }
    }
}
