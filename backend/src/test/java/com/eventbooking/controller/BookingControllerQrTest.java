package com.eventbooking.controller;

import com.eventbooking.exception.BadRequestException;
import com.eventbooking.security.CustomUserDetails;
import com.eventbooking.service.BookingService;
import com.eventbooking.service.QRCodeService;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;

class BookingControllerQrTest {

    @Test
    void returnsPngForRequestedTicketAfterOwnershipCheck() {
        BookingService bookingService = mock(BookingService.class);
        CustomUserDetails user = mock(CustomUserDetails.class);
        when(user.getId()).thenReturn(10L);
        when(bookingService.getBookingQrCode(25L, 10L)).thenReturn("token-one,token-two");
        BookingController controller = new BookingController(bookingService, new QRCodeService());

        ResponseEntity<byte[]> response = controller.getQrCodeImage(user, 25L, 2);

        assertEquals(MediaType.IMAGE_PNG, response.getHeaders().getContentType());
        assertNotNull(response.getBody());
        assertTrue(response.getBody().length > 100);
    }

    @Test
    void rejectsTicketIndexOutsideBookingRange() {
        BookingService bookingService = mock(BookingService.class);
        CustomUserDetails user = mock(CustomUserDetails.class);
        when(user.getId()).thenReturn(10L);
        when(bookingService.getBookingQrCode(25L, 10L)).thenReturn("one-token");
        BookingController controller = new BookingController(bookingService, new QRCodeService());

        assertThrows(BadRequestException.class, () -> controller.getQrCodeImage(user, 25L, 2));
    }
}
