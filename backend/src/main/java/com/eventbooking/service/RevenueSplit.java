package com.eventbooking.service;

import java.math.BigDecimal;
import java.math.RoundingMode;

public record RevenueSplit(BigDecimal tickets, BigDecimal fees, BigDecimal rate, BigDecimal commission) {
    public static RevenueSplit calculate(BigDecimal tickets, BigDecimal fees, BigDecimal rate) {
        var commission = tickets.multiply(rate).movePointLeft(2).setScale(0, RoundingMode.HALF_UP);
        return new RevenueSplit(tickets, fees, rate, commission);
    }

    public BigDecimal organizer() {
        return tickets.subtract(commission);
    }

    public BigDecimal platform() {
        return fees.add(commission);
    }
}
