package com.eventbooking.service;

import com.eventbooking.dto.request.BookingRequest;
import com.eventbooking.entity.enums.BookingStatus;
import com.eventbooking.dto.response.BookingResponse;
import com.eventbooking.dto.response.PageResponse;

public interface BookingService {
    BookingResponse createBooking(Long userId, BookingRequest request);
    BookingResponse getBookingById(Long id, Long userId);
    PageResponse<BookingResponse> getMyBookings(Long userId, int page, int size);
    void cancelBooking(Long id, Long userId);
    PageResponse<BookingResponse> getAllBookings(int page, int size, BookingStatus status, String keyword);
    String getBookingQrCode(Long id, Long userId);
}
