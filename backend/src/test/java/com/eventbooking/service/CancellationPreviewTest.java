package com.eventbooking.service;

import com.eventbooking.entity.Booking;
import com.eventbooking.entity.Event;
import com.eventbooking.entity.Payment;
import com.eventbooking.entity.enums.BookingStatus;
import com.eventbooking.entity.enums.PaymentStatus;
import com.eventbooking.repository.BookingRepository;
import com.eventbooking.repository.EventRepository;
import com.eventbooking.security.SecurityUtils;
import com.eventbooking.service.impl.EventCancellationServiceImpl;
import org.junit.jupiter.api.Test;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.Mockito.*;

class CancellationPreviewTest {
    @Test
    void countAllConfirmedTicketsButOnlyRefundSuccessfulPayments() {
        var events = mock(EventRepository.class);
        var bookings = mock(BookingRepository.class);
        var security = mock(SecurityUtils.class);
        var service = new EventCancellationServiceImpl(null, events, bookings, null, null, null, security);
        when(security.isCurrentUserAdmin()).thenReturn(true);
        when(events.findById(1L)).thenReturn(Optional.of(new Event()));
        var paid = Payment.builder().status(PaymentStatus.SUCCESS).amount(BigDecimal.TEN).build();
        var failed = Payment.builder().status(PaymentStatus.FAILED).amount(BigDecimal.ONE).build();
        when(bookings.findByEventIdAndStatusIn(1L, List.of(BookingStatus.CONFIRMED))).thenReturn(List.of(
                Booking.builder().totalTickets(2).payment(paid).build(),
                Booking.builder().totalTickets(1).payment(failed).build(),
                Booking.builder().totalTickets(1).build()));
        var stats = service.getCancellationStats(1L);
        assertEquals(4L, stats.get("totalTicketsSold"));
        assertEquals(BigDecimal.TEN, stats.get("totalRefundAmount"));
    }
}
