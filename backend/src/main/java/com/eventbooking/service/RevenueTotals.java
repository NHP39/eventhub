package com.eventbooking.service;

import com.eventbooking.entity.BookingDetail;
import com.eventbooking.entity.Payment;
import com.eventbooking.entity.enums.PaymentStatus;

import java.math.BigDecimal;
import java.util.List;

public record RevenueTotals(BigDecimal tickets, BigDecimal fees, BigDecimal refunded, BigDecimal simulatedRefunds) {
    private static final BigDecimal ZERO = BigDecimal.ZERO;
    public static final RevenueTotals EMPTY = new RevenueTotals(ZERO, ZERO, ZERO, ZERO);

    public static BigDecimal ticketPrincipal(Payment payment) {
        return payment.getBooking().getBookingDetails().stream().map(BookingDetail::getSubtotal)
                .reduce(ZERO, BigDecimal::add).min(payment.getAmount()).max(ZERO);
    }

    public static RevenueTotals from(List<Payment> payments) {
        return payments.stream().map(RevenueTotals::fromPayment).reduce(EMPTY, RevenueTotals::plus);
    }

    private static RevenueTotals fromPayment(Payment payment) {
        BigDecimal tickets = ticketPrincipal(payment);
        boolean refunded = payment.getStatus() == PaymentStatus.REFUNDED && payment.getRefundAt() != null;
        return new RevenueTotals(tickets, payment.getAmount().subtract(tickets),
                refunded && Boolean.FALSE.equals(payment.getRefundSimulated()) ? payment.getAmount() : ZERO,
                refunded && Boolean.TRUE.equals(payment.getRefundSimulated()) ? payment.getAmount() : ZERO);
    }

    public RevenueTotals plus(RevenueTotals other) {
        return new RevenueTotals(tickets.add(other.tickets), fees.add(other.fees), refunded.add(other.refunded),
                simulatedRefunds.add(other.simulatedRefunds));
    }
}
