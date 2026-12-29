package com.eventbooking.service;

import com.eventbooking.entity.Booking;
import java.util.Arrays;
import java.util.HashSet;
import java.util.List;
import java.util.stream.IntStream;

/** Reads attendance using the same one-based order as the QR image endpoint. */
public final class BookingCheckIn {
    private BookingCheckIn() {}

    public static boolean isLegacy(Booking booking) {
        return booking.getCheckedInTicketTokens() == null && Boolean.TRUE.equals(booking.getIsCheckedIn());
    }

    public static List<String> tokens(Booking booking) {
        String qr = booking.getQrSecretToken();
        return qr == null || qr.isBlank() ? List.of() : Arrays.asList(qr.split(","));
    }

    public static List<Integer> usedTicketNumbers(Booking booking) {
        String checkedIn = booking.getCheckedInTicketTokens();
        if (checkedIn == null || checkedIn.isBlank()) return List.of();
        var used = new HashSet<>(Arrays.asList(checkedIn.split(",")));
        var issued = tokens(booking);
        return IntStream.range(0, issued.size())
                .filter(index -> !issued.get(index).isBlank() && used.contains(issued.get(index)))
                .map(index -> index + 1).boxed().toList();
    }

    public static int count(Booking booking) {
        // Old data only establishes that the order was checked in.
        return isLegacy(booking) ? 1 : usedTicketNumbers(booking).size();
    }
}
