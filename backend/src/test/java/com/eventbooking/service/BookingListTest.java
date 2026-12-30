package com.eventbooking.service;

import com.eventbooking.entity.enums.BookingStatus;
import com.eventbooking.repository.BookingRepository;
import com.eventbooking.security.SecurityUtils;
import com.eventbooking.service.impl.BookingServiceImpl;
import org.junit.jupiter.api.Test;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;

import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.Mockito.*;

class BookingListTest {
    private final BookingRepository repository = mock(BookingRepository.class);
    private final SecurityUtils security = mock(SecurityUtils.class);
    private final BookingServiceImpl service = new BookingServiceImpl(repository, null, null, null,
            null, null, null, security, null);

    @Test
    void managerScopeAndFiltersApplyBeforePagination() {
        when(security.isCurrentUserManager()).thenReturn(true);
        when(security.getCurrentUserId()).thenReturn(9L);
        var page = PageRequest.of(1, 20, Sort.by("bookingDate", "id").descending());
        when(repository.searchOrders(false, 9L, BookingStatus.PENDING, "Music", page)).thenReturn(Page.empty(page));
        service.getAllBookings(1, 20, BookingStatus.PENDING, " Music ");
        verify(repository).searchOrders(false, 9L, BookingStatus.PENDING, "Music", page);
    }

    @Test
    void userCannotListAdministrativeOrders() {
        assertThrows(AccessDeniedException.class, () -> service.getAllBookings(0, 20, null, ""));
        verifyNoInteractions(repository);
    }
}
