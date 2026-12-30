package com.eventbooking.mapper;

import com.eventbooking.dto.response.BookingDetailResponse;
import com.eventbooking.dto.response.BookingResponse;
import com.eventbooking.entity.Booking;
import com.eventbooking.entity.BookingDetail;
import com.eventbooking.service.BookingCheckIn;
import org.springframework.stereotype.Component;

import java.math.BigDecimal;
import java.util.List;

@Component
public class BookingMapper {

    private final PaymentMapper paymentMapper;

    public BookingMapper(PaymentMapper paymentMapper) {
        this.paymentMapper = paymentMapper;
    }

    public BookingResponse toResponse(Booking booking) {
        return toResponse(booking, true);
    }

    public BookingResponse toResponse(Booking booking, boolean includeQr) {
        List<BookingDetailResponse> details = booking.getBookingDetails() == null ? List.of()
                : booking.getBookingDetails().stream().map(this::toDetailResponse).toList();
        return BookingResponse.builder()
                .id(booking.getId())
                .bookingCode(booking.getBookingCode())
                .userId(booking.getUser().getId())
                .userFullName(booking.getUser().getFullName())
                .userEmail(booking.getUser().getEmail())
                .eventId(booking.getEvent().getId())
                .eventTitle(booking.getEvent().getTitle())
                .totalTickets(booking.getTotalTickets())
                .totalAmount(booking.getTotalAmount())
                .serviceFee(serviceFee(booking.getTotalAmount(), details))
                .expiresAt(booking.getExpiresAt())
                .zalopayStarted(booking.getZalopayTransactionId() != null)
                .status(booking.getStatus())
                .qrSecretToken(includeQr && booking.getStatus() == com.eventbooking.entity.enums.BookingStatus.CONFIRMED
                        && booking.getEvent().getStatus() != com.eventbooking.entity.enums.EventStatus.CANCELLED
                        ? booking.getQrSecretToken() : null)
                .isCheckedIn(booking.getIsCheckedIn())
                .checkedInTicketNumbers(includeQr ? BookingCheckIn.usedTicketNumbers(booking) : null)
                .checkedInTicketCount(BookingCheckIn.count(booking))
                .legacyCheckIn(BookingCheckIn.isLegacy(booking))
                .note(booking.getNote())
                .bookingDate(booking.getBookingDate())
                .eventDate(booking.getEventDate())
                .bookingDetails(details)
                .payment(booking.getPayment() != null
                        ? paymentMapper.toResponse(booking.getPayment()) : null)
                .createdAt(booking.getCreatedAt())
                .build();
    }

    private BigDecimal serviceFee(BigDecimal total, List<BookingDetailResponse> details) {
        if (total == null || details.isEmpty() || details.stream().anyMatch(detail -> detail.getSubtotal() == null)) {
            return null;
        }
        BigDecimal ticketSubtotal = details.stream().map(BookingDetailResponse::getSubtotal)
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        BigDecimal fee = total.subtract(ticketSubtotal);
        return fee.signum() < 0 ? null : fee;
    }

    public BookingDetailResponse toDetailResponse(BookingDetail detail) {
        return BookingDetailResponse.builder()
                .id(detail.getId())
                .ticketCategoryId(detail.getTicketCategory().getId())
                .ticketCategoryName(detail.getTicketCategory().getName())
                .zoneName(detail.getTicketCategory().getZone().getName())
                .quantity(detail.getQuantity())
                .unitPrice(detail.getUnitPrice())
                .subtotal(detail.getSubtotal())
                .build();
    }
}
