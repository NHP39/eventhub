package com.eventbooking.service;

import com.eventbooking.entity.Event;
import com.eventbooking.entity.enums.EventStatus;
import com.eventbooking.exception.BadRequestException;
import org.junit.jupiter.api.Test;

import java.time.LocalDateTime;

import static org.junit.jupiter.api.Assertions.*;

class EventRulesTest {
    private final LocalDateTime starts = LocalDateTime.of(2027, 1, 15, 20, 0);

    @Test
    void salesIncludeOpeningAndExcludeClosingAndEventStart() {
        var event = Event.builder().status(EventStatus.PUBLISHED).startTime(starts)
                .saleStartTime(starts.minusDays(2)).saleEndTime(starts.minusHours(1)).build();
        assertFalse(EventRules.isOnSale(event, event.getSaleStartTime().minusNanos(1)));
        assertTrue(EventRules.isOnSale(event, event.getSaleStartTime()));
        assertTrue(EventRules.isOnSale(event, event.getSaleEndTime().minusNanos(1)));
        assertFalse(EventRules.isOnSale(event, event.getSaleEndTime()));
        assertFalse(EventRules.isOnSale(event, starts));
    }

    @Test
    void saleEndMayEqualEventStartButCannotFollowIt() {
        assertDoesNotThrow(() -> EventRules.validateSaleWindow(starts.minusDays(1), starts, starts));
        assertThrows(BadRequestException.class, () -> EventRules.validateSaleWindow(starts, starts, starts));
        assertThrows(BadRequestException.class, () -> EventRules.validateSaleWindow(starts.minusDays(1), starts.plusNanos(1), starts));
    }

    @Test
    void checkInIncludesTwelveHourBoundaryAndExcludesEventEnd() {
        var event = Event.builder().status(EventStatus.PUBLISHED).startTime(starts).endTime(starts.plusDays(2)).build();
        assertFalse(EventRules.canCheckIn(event, starts.minusHours(12).minusNanos(1)));
        assertTrue(EventRules.canCheckIn(event, starts.minusHours(12)));
        assertTrue(EventRules.canCheckIn(event, starts.plusDays(1)));
        assertFalse(EventRules.canCheckIn(event, event.getEndTime()));
        event.setStatus(EventStatus.CANCELLED);
        assertFalse(EventRules.canCheckIn(event, starts));
    }
}
