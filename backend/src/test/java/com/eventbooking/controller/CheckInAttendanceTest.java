package com.eventbooking.controller;

import com.eventbooking.entity.*;
import com.eventbooking.entity.enums.*;
import com.eventbooking.mapper.BookingMapper;
import com.eventbooking.mapper.PaymentMapper;
import com.eventbooking.repository.*;
import com.eventbooking.security.SecurityUtils;
import com.eventbooking.service.EventRules;
import com.eventbooking.service.impl.EventServiceImpl;
import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class CheckInAttendanceTest {
    @Test
    void attendanceAndQrStatusFollowEachTicketEvenWhenScansRepeat() {
        var now = EventRules.now();
        var event = Event.builder().id(7L).title("Fixture").status(EventStatus.ONGOING)
                .startTime(now.minusHours(1)).endTime(now.plusHours(1)).build();
        var category = TicketCategory.builder().id(8L).name("Standard").zone(Zone.builder().name("Fixture").build())
                .totalQuantity(2).remainingQuantity(0).build();
        var detail = BookingDetail.builder().ticketCategory(category).quantity(2)
                .subtotal(BigDecimal.valueOf(20000)).build();
        var booking = Booking.builder().event(event).user(User.builder().fullName("Fixture").build())
                .bookingCode("BK-FIXTURE").status(BookingStatus.CONFIRMED).totalTickets(2)
                .totalAmount(BigDecimal.valueOf(40000)).bookingDetails(List.of(detail))
                .qrSecretToken("first,second").build();
        var payment = Payment.builder().booking(booking).status(PaymentStatus.SUCCESS)
                .amount(booking.getTotalAmount()).build();
        booking.setPayment(payment);
        var bookings = mock(BookingRepository.class);
        var events = mock(EventRepository.class);
        var categories = mock(TicketCategoryRepository.class);
        var payments = mock(PaymentRepository.class);
        var security = mock(SecurityUtils.class);
        when(events.findByIdForUpdate(7L)).thenReturn(Optional.of(event));
        when(events.findById(7L)).thenReturn(Optional.of(event));
        when(bookings.findByQrTokenForUpdate(anyString())).thenReturn(Optional.of(booking));
        when(bookings.findByEventIdAndStatusIn(7L, List.of(BookingStatus.CONFIRMED))).thenReturn(List.of(booking));
        when(categories.findByEventId(7L)).thenReturn(List.of(category));
        when(payments.findReceived(null, 7L)).thenReturn(List.of(payment));
        var controller = new CheckInController(bookings, security, events);
        var service = new EventServiceImpl(events, null, null, null, bookings, categories, null, security, payments);
        var mapper = new BookingMapper(new PaymentMapper());

        String[] scans = {"first", "first", "second", "second"};
        assertTrue(mapper.toResponse(booking).getCheckedInTicketNumbers().isEmpty());
        assertEquals(0, service.getEventStats(7L).getAttendees().getFirst().getCheckedInTicketCount());
        for (int i = 0; i < scans.length; i++) {
            int number = i / 2 + 1;
            var response = controller.checkIn(7L, new CheckInController.CheckInRequest(scans[i]));
            assertEquals(i % 2 == 0 ? 200 : 400, response.getStatusCode().value());
            assertEquals(String.valueOf(number), response.getBody().get("ticketNumber"));
            var stats = service.getEventStats(7L);
            assertEquals(number, stats.getTotalCheckedIn());
            assertEquals(number, stats.getAttendees().getFirst().getCheckedInTicketCount());
            assertEquals(number * 50.0, stats.getAttendanceRate());
            assertEquals(BigDecimal.valueOf(40000), stats.getTotalRevenue());
            assertEquals(number == 1 ? List.of(1) : List.of(1, 2), mapper.toResponse(booking).getCheckedInTicketNumbers());
        }

        booking.setCheckedInTicketTokens(null);
        assertTrue(mapper.toResponse(booking).isLegacyCheckIn());
        assertTrue(mapper.toResponse(booking).getCheckedInTicketNumbers().isEmpty());
        assertTrue(service.getEventStats(7L).getAttendees().getFirst().isLegacyCheckIn());
    }
}
