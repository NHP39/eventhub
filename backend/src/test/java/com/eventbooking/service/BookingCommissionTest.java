package com.eventbooking.service;

import com.eventbooking.dto.request.BookingDetailRequest;
import com.eventbooking.dto.request.BookingRequest;
import com.eventbooking.entity.*;
import com.eventbooking.entity.enums.EventStatus;
import com.eventbooking.entity.enums.TicketStatus;
import com.eventbooking.mapper.BookingMapper;
import com.eventbooking.repository.*;
import com.eventbooking.security.SecurityUtils;
import com.eventbooking.service.impl.BookingServiceImpl;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class BookingCommissionTest {
    @Test
    void checkoutSnapshotsFiveEightAndZeroPercentWithoutChangingCustomerTotal() {
        var bookings = mock(BookingRepository.class);
        var categories = mock(TicketCategoryRepository.class);
        var users = mock(UserRepository.class);
        var events = mock(EventRepository.class);
        var config = mock(SystemConfigService.class);
        var service = new BookingServiceImpl(bookings, mock(BookingDetailRepository.class), events, users,
                categories, config, mock(BookingMapper.class), mock(SecurityUtils.class), mock(BookingLifecycle.class));
        var now = EventRules.now();
        var event = Event.builder().id(1L).status(EventStatus.PUBLISHED).startTime(now.plusDays(1))
                .endTime(now.plusDays(2)).saleStartTime(now.minusDays(1)).saleEndTime(now.plusHours(10)).build();
        var category = TicketCategory.builder().event(event).zone(Zone.builder().isActive(true).build())
                .remainingQuantity(10).soldQuantity(0).status(TicketStatus.AVAILABLE).price(new BigDecimal("10000")).build();
        var item = new BookingDetailRequest();
        item.setTicketCategoryId(9L);
        item.setQuantity(2);
        var request = new BookingRequest();
        request.setEventId(event.getId());
        request.setItems(List.of(item));

        when(users.findById(4L)).thenReturn(Optional.of(User.builder().id(4L).build()));
        when(events.findByIdForUpdate(event.getId())).thenReturn(Optional.of(event));
        when(categories.findByIdForUpdate(9L)).thenReturn(Optional.of(category));
        when(bookings.save(any())).thenAnswer(invocation -> invocation.getArgument(0));
        when(config.getConfigValue("SERVICE_FEE", "0")).thenReturn("10000");
        when(config.getConfigValue("COMMISSION_RATE", "0")).thenReturn("5", "8", "0");

        for (int n = 0; n < 3; n++) service.createBooking(4L, request);
        var rows = ArgumentCaptor.forClass(Booking.class);
        verify(bookings, times(3)).save(rows.capture());
        assertThat(rows.getAllValues()).allSatisfy(b -> {
            assertThat(b.getTotalAmount()).isEqualByComparingTo("40000");
            assertThat(b.getTicketAmount()).isEqualByComparingTo("20000");
            assertThat(b.getServiceFeeAmount()).isEqualByComparingTo("20000");
        });
        assertThat(rows.getAllValues()).extracting(Booking::getCommissionAmount)
                .containsExactly(new BigDecimal("1000"), new BigDecimal("1600"), BigDecimal.ZERO);
        assertThat(rows.getAllValues()).extracting(Booking::getCommissionRate)
                .containsExactly(new BigDecimal("5"), new BigDecimal("8"), BigDecimal.ZERO);
    }
}
