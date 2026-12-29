package com.eventbooking.service;

import com.eventbooking.entity.Event;
import com.eventbooking.entity.TicketCategory;
import com.eventbooking.entity.enums.EventStatus;
import com.eventbooking.entity.enums.TicketStatus;
import com.eventbooking.exception.BadRequestException;

import java.time.LocalDateTime;
import java.time.ZoneId;

public final class EventRules {
    public static final ZoneId VIETNAM = ZoneId.of("Asia/Ho_Chi_Minh");

    private EventRules() {}

    public static LocalDateTime now() { return LocalDateTime.now(VIETNAM); }

    public static String normalizedName(String value) { return value.strip().replaceAll("(?U)\\s+", " "); }

    public static boolean isOnSale(Event event, LocalDateTime now) {
        return event.getStatus() == EventStatus.PUBLISHED && event.getSaleStartTime() != null
                && event.getSaleEndTime() != null && !now.isBefore(event.getSaleStartTime())
                && now.isBefore(event.getSaleEndTime()) && now.isBefore(event.getStartTime());
    }

    public static boolean canCheckIn(Event event, LocalDateTime now) {
        return (event.getStatus() == EventStatus.PUBLISHED || event.getStatus() == EventStatus.ONGOING)
                && !now.isBefore(event.getStartTime().minusHours(12)) && now.isBefore(event.getEndTime());
    }

    public static void validateSaleWindow(LocalDateTime saleStart, LocalDateTime saleEnd, LocalDateTime eventStart) {
        if (!hasValidSaleWindow(saleStart, saleEnd, eventStart)) {
            throw new BadRequestException("Mở bán phải trước khi đóng bán và đóng bán không được sau giờ bắt đầu sự kiện");
        }
    }

    public static boolean hasValidSaleWindow(LocalDateTime saleStart, LocalDateTime saleEnd, LocalDateTime eventStart) {
        return saleStart != null && saleEnd != null && eventStart != null
                && saleStart.isBefore(saleEnd) && !saleEnd.isAfter(eventStart);
    }

    public static boolean isAvailableTicket(TicketCategory ticket) {
        return isOfferedTicket(ticket) && ticket.getRemainingQuantity() > 0;
    }

    public static boolean isOfferedTicket(TicketCategory ticket) {
        return ticket.getStatus() == TicketStatus.AVAILABLE && Boolean.TRUE.equals(ticket.getZone().getIsActive());
    }
}
