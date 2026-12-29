package com.eventbooking.mapper;

import com.eventbooking.entity.*;
import com.eventbooking.entity.enums.*;
import com.eventbooking.service.EventRules;
import java.math.BigDecimal;
import java.util.List;
import org.junit.jupiter.api.Test;
import static org.junit.jupiter.api.Assertions.*;

class EventMapperInventoryTest {
    @Test
    void inventoryStaysSoldOutAfterTheSaleCloses() {
        var now = EventRules.now();
        var ticket = TicketCategory.builder().zone(Zone.builder().isActive(true).build())
                .remainingQuantity(2).price(BigDecimal.TEN).status(TicketStatus.AVAILABLE).build();
        var event = Event.builder().status(EventStatus.PUBLISHED).venue(Venue.builder().build())
                .saleStartTime(now.minusHours(1)).saleEndTime(now.plusMinutes(15))
                .startTime(now.plusHours(1)).endTime(now.plusHours(3)).ticketCategories(List.of(ticket)).build();
        var mapper = new EventMapper(null, null, null);
        assertTrue(mapper.toResponse(event).getOnSale());
        assertFalse(mapper.toResponse(event).getIsSoldOut());
        ticket.setRemainingQuantity(0);
        assertFalse(mapper.toResponse(event).getOnSale());
        assertTrue(mapper.toResponse(event).getIsSoldOut());
        event.setSaleEndTime(now.minusMinutes(1));
        assertFalse(mapper.toResponse(event).getOnSale());
        assertTrue(mapper.toResponse(event).getIsSoldOut());
        event.setStatus(EventStatus.ONGOING);
        assertTrue(mapper.toResponse(event).getIsSoldOut());
        ticket.setStatus(TicketStatus.CLOSED);
        assertFalse(mapper.toResponse(event).getIsSoldOut());
    }
}
