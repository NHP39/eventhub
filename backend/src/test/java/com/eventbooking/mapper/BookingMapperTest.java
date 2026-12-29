package com.eventbooking.mapper;

import com.eventbooking.entity.Booking;
import com.eventbooking.entity.BookingDetail;
import com.eventbooking.entity.Event;
import com.eventbooking.entity.TicketCategory;
import com.eventbooking.entity.User;
import com.eventbooking.entity.Zone;
import com.eventbooking.entity.enums.BookingStatus;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;

import java.math.BigDecimal;
import java.util.List;

import static org.junit.jupiter.api.Assertions.assertEquals;

class BookingMapperTest {
    @ParameterizedTest
    @CsvSource({
            "CONFIRMED, 1, 250000, 260000, 10000",
            "CANCELLED, 1, 250000, 260000, 10000",
            "CONFIRMED, 2, 500000, 520000, 20000",
            "CONFIRMED, 2, 0, 0, 0"
    })
    void returnsTheFeeFromTheStoredBookingAmounts(BookingStatus status, int quantity,
                                                   long subtotal, long total, long fee) {
        var ticket = TicketCategory.builder().zone(Zone.builder().name("Khu tham dự").build())
                .price(BigDecimal.valueOf(290000)).build();
        var detail = BookingDetail.builder().ticketCategory(ticket).quantity(quantity)
                .subtotal(BigDecimal.valueOf(subtotal)).build();
        var booking = Booking.builder().user(User.builder().build()).event(Event.builder().build())
                .status(status).totalAmount(BigDecimal.valueOf(total)).bookingDetails(List.of(detail)).build();

        var response = new BookingMapper(new PaymentMapper()).toResponse(booking);

        assertEquals(BigDecimal.valueOf(fee), response.getServiceFee());
        assertEquals(BigDecimal.valueOf(total), response.getTotalAmount());
    }
}
