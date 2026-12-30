package com.eventbooking.service;

import com.eventbooking.entity.BookingDetail;
import com.eventbooking.entity.Payment;
import com.eventbooking.entity.enums.PaymentStatus;

import java.math.BigDecimal;
import java.util.List;

public record RevenueTotals(BigDecimal tickets, BigDecimal fees, BigDecimal refunded, BigDecimal simulatedRefunds,
                            BigDecimal commission, BigDecimal organizer, long ordersNeedingReview) {
    private static final BigDecimal ZERO = BigDecimal.ZERO;
    public static final RevenueTotals EMPTY = new RevenueTotals(ZERO, ZERO, ZERO, ZERO, ZERO, ZERO, 0);

    public static BigDecimal ticketPrincipal(Payment payment) {
        if (payment.getBooking().getTicketAmount() != null) {
            return payment.getBooking().getTicketAmount().min(payment.getAmount());
        }
        return payment.getBooking().getBookingDetails().stream().map(BookingDetail::getSubtotal)
                .reduce(ZERO, BigDecimal::add).min(payment.getAmount()).max(ZERO);
    }

    public static RevenueTotals from(List<Payment> payments) {
        return payments.stream().map(RevenueTotals::fromPayment).reduce(EMPTY, RevenueTotals::plus);
    }

    private static RevenueTotals fromPayment(Payment payment) {
        BigDecimal tickets = ticketPrincipal(payment);
        boolean refunded = payment.getStatus() == PaymentStatus.REFUNDED && payment.getRefundAt() != null;
        var booking = payment.getBooking();
        boolean review = !refunded && (booking.getCommissionAmount() == null
                || booking.getTotalAmount().compareTo(payment.getAmount()) != 0 || payment.getTransactionId() == null);
        boolean confirmed = booking.getStatus() == com.eventbooking.entity.enums.BookingStatus.CONFIRMED
                || booking.getQrSecretToken() != null;
        BigDecimal commission = !review && !refunded && confirmed ? booking.getCommissionAmount() : ZERO;
        return new RevenueTotals(tickets, payment.getAmount().subtract(tickets),
                refunded && Boolean.FALSE.equals(payment.getRefundSimulated()) ? payment.getAmount() : ZERO,
                refunded && Boolean.TRUE.equals(payment.getRefundSimulated()) ? payment.getAmount() : ZERO,
                commission, !review && !refunded && confirmed ? tickets.subtract(commission) : ZERO, review ? 1 : 0);
    }

    public RevenueTotals plus(RevenueTotals other) {
        return new RevenueTotals(tickets.add(other.tickets), fees.add(other.fees), refunded.add(other.refunded),
                simulatedRefunds.add(other.simulatedRefunds), commission.add(other.commission),
                organizer.add(other.organizer), ordersNeedingReview + other.ordersNeedingReview);
    }
}
