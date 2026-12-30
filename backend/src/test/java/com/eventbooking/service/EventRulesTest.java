package com.eventbooking.service;

import com.eventbooking.dto.request.EventRequest;
import com.eventbooking.entity.Event;
import com.eventbooking.entity.TicketCategory;
import com.eventbooking.entity.User;
import com.eventbooking.entity.Venue;
import com.eventbooking.entity.Zone;
import com.eventbooking.entity.enums.EventStatus;
import com.eventbooking.entity.enums.TicketStatus;
import com.eventbooking.exception.BadRequestException;
import com.eventbooking.mapper.EventMapper;
import com.eventbooking.mapper.TicketCategoryMapper;
import com.eventbooking.mapper.VenueMapper;
import com.eventbooking.mapper.ZoneMapper;
import com.eventbooking.repository.BookingRepository;
import com.eventbooking.repository.EventRepository;
import com.eventbooking.repository.PaymentRepository;
import com.eventbooking.repository.SearchHistoryRepository;
import com.eventbooking.repository.TicketCategoryRepository;
import com.eventbooking.repository.UserRepository;
import com.eventbooking.repository.VenueRepository;
import com.eventbooking.security.SecurityUtils;
import com.eventbooking.service.impl.EventServiceImpl;
import com.eventbooking.service.impl.TicketCategoryServiceImpl;
import com.eventbooking.repository.ZoneRepository;
import com.eventbooking.exception.ResourceNotFoundException;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;

import java.time.LocalDateTime;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class EventRulesTest {
    @Test
    void draftTicketListsFollowEventVisibility() {
        var events = mock(EventRepository.class);
        var tickets = mock(TicketCategoryRepository.class);
        var security = mock(SecurityUtils.class);
        var service = new TicketCategoryServiceImpl(tickets, events, mock(ZoneRepository.class),
                mock(TicketCategoryMapper.class), security, mock(VenueRepository.class));
        var event = Event.builder().manager(User.builder().id(3L).build()).status(EventStatus.DRAFT).build();
        when(events.findById(1L)).thenReturn(Optional.of(event));
        when(security.getCurrentUserId()).thenReturn(2L);
        assertThrows(ResourceNotFoundException.class, () -> service.getByEventId(1L));
        event.setStatus(EventStatus.PENDING_REVIEW);
        assertThrows(ResourceNotFoundException.class, () -> service.getByEventId(1L));
        verifyNoInteractions(tickets);
        when(security.getCurrentUserId()).thenReturn(3L);
        service.getByEventId(1L);
        when(security.getCurrentUserId()).thenReturn(2L);
        when(security.isCurrentUserAdmin()).thenReturn(true);
        service.getByEventId(1L);
        when(security.isCurrentUserAdmin()).thenReturn(false);
        event.setStatus(EventStatus.PUBLISHED);
        service.getByEventId(1L);
        verify(tickets, times(3)).findByEventId(1L);
    }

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

    @Test
    void managerDraftNeedsValidTicketsAndExplicitSubmissionBeforeAdminCanApprove() {
        var events = mock(EventRepository.class);
        var venues = mock(VenueRepository.class);
        var users = mock(UserRepository.class);
        var tickets = mock(TicketCategoryRepository.class);
        var security = mock(SecurityUtils.class);
        var mapper = new EventMapper(mock(VenueMapper.class), mock(TicketCategoryMapper.class), mock(ZoneMapper.class));
        var service = new EventServiceImpl(events, venues, users, mock(SearchHistoryRepository.class),
                mock(BookingRepository.class), tickets, mapper, security, mock(PaymentRepository.class));
        var manager = User.builder().id(2L).build();
        var venue = Venue.builder().id(3L).isActive(true).build();
        when(security.isCurrentUserManager()).thenReturn(true);
        when(security.getCurrentUserId()).thenReturn(2L);
        when(users.findById(2L)).thenReturn(Optional.of(manager));
        when(venues.findByIdForUpdate(3L)).thenReturn(Optional.of(venue));
        when(events.save(any(Event.class))).thenAnswer(call -> {
            Event event = call.getArgument(0);
            event.setId(1L);
            return event;
        });
        var request = new EventRequest();
        request.setVenueId(3L);
        request.setTitle("Workshop");
        request.setIsFeatured(true);
        var start = EventRules.now().plusDays(2);
        request.setStartTime(start);
        request.setEndTime(start.plusHours(2));
        request.setSaleStartTime(start.minusDays(1));
        request.setSaleEndTime(start.minusHours(1));
        assertEquals(EventStatus.DRAFT, service.createEvent(request).getStatus());
        var saved = org.mockito.ArgumentCaptor.forClass(Event.class);
        verify(events).save(saved.capture());
        Event event = saved.getValue();
        assertFalse(event.getIsFeatured());
        when(events.findVenueId(1L)).thenReturn(Optional.of(3L));
        when(events.findByIdForUpdate(1L)).thenReturn(Optional.of(event));

        assertThrows(BadRequestException.class, () -> service.updateEventStatus(1L, EventStatus.PENDING_REVIEW));
        assertEquals(EventStatus.DRAFT, event.getStatus());
        assertFalse(mapper.toResponse(event).isReadyForApproval());

        var zone = Zone.builder().isActive(false).build();
        var ticket = TicketCategory.builder().zone(zone).status(TicketStatus.AVAILABLE).remainingQuantity(5).build();
        event.getTicketCategories().add(ticket);
        when(tickets.findByEventId(1L)).thenReturn(List.of(ticket));
        assertThrows(BadRequestException.class, () -> service.updateEventStatus(1L, EventStatus.PENDING_REVIEW));
        zone.setIsActive(true);

        service.updateEventStatus(1L, EventStatus.PENDING_REVIEW);
        assertEquals(EventStatus.PENDING_REVIEW, event.getStatus());
        assertTrue(mapper.toResponse(event).isReadyForApproval());
        assertThrows(AccessDeniedException.class, () -> service.updateEventStatus(1L, EventStatus.PUBLISHED));

        when(security.isCurrentUserManager()).thenReturn(false);
        service.updateEventStatus(1L, EventStatus.DRAFT);
        assertFalse(mapper.toResponse(event).isReadyForApproval());
        assertThrows(BadRequestException.class, () -> service.updateEventStatus(1L, EventStatus.PUBLISHED));
        service.updateEventStatus(1L, EventStatus.PENDING_REVIEW);
        service.updateEventStatus(1L, EventStatus.PUBLISHED);
        assertEquals(EventStatus.PUBLISHED, event.getStatus());
        when(security.isCurrentUserManager()).thenReturn(true);
        event.setStatus(EventStatus.ONGOING);
        assertThrows(BadRequestException.class, () -> service.updateEventStatus(1L, EventStatus.CANCELLED));
        assertEquals(EventStatus.ONGOING, event.getStatus());
    }
}
