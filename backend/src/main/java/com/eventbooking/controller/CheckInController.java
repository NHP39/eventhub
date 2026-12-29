package com.eventbooking.controller;

import com.eventbooking.entity.Booking;
import com.eventbooking.entity.enums.BookingStatus;
import com.eventbooking.entity.enums.EventStatus;
import com.eventbooking.entity.enums.PaymentStatus;
import com.eventbooking.exception.BadRequestException;
import com.eventbooking.exception.ResourceNotFoundException;
import com.eventbooking.repository.BookingRepository;
import com.eventbooking.repository.EventRepository;
import com.eventbooking.security.SecurityUtils;
import com.eventbooking.service.BookingCheckIn;
import com.eventbooking.service.EventRules;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/** Xác nhận từng vé điện tử tại cổng sự kiện. */
@RestController
@RequestMapping("/api/checkin")
public class CheckInController {

    private final BookingRepository bookingRepository;
    private final SecurityUtils securityUtils;
    private final EventRepository events;

    public CheckInController(BookingRepository bookingRepository, SecurityUtils securityUtils, EventRepository events) {
        this.bookingRepository = bookingRepository;
        this.securityUtils = securityUtils;
        this.events = events;
    }

    @GetMapping("/events")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    @Transactional(readOnly = true)
    public List<CheckInEvent> listEvents() {
        var now = EventRules.now();
        Long managerId = securityUtils.isCurrentUserAdmin() ? null : securityUtils.getCurrentUserId();
        return events.findCheckInEvents(managerId, now, now.plusHours(12)).stream()
                .map(event -> new CheckInEvent(event.getId(), event.getTitle(), event.getStartTime())).toList();
    }

    @PostMapping("/events/{eventId}")
    @PreAuthorize("hasAnyRole('ADMIN', 'MANAGER')")
    @Transactional
    public ResponseEntity<Map<String, String>> checkIn(@PathVariable Long eventId, @Valid @RequestBody CheckInRequest request) {
        var event = events.findByIdForUpdate(eventId).orElseThrow(() -> new ResourceNotFoundException("Sự kiện không tồn tại"));
        if (securityUtils.isCurrentUserManager() && (event.getManager() == null
                || !event.getManager().getId().equals(securityUtils.getCurrentUserId()))) {
            throw new AccessDeniedException("Bạn không có quyền check-in sự kiện này");
        }
        var now = EventRules.now();
        if (!EventRules.canCheckIn(event, now)) {
            throw new BadRequestException("Sự kiện không trong khung giờ check-in");
        }

        String token = request.token().strip();
        Booking booking = token.contains(",") ? null : bookingRepository.findByQrTokenForUpdate(token).orElse(null);
        if (booking == null || booking.getStatus() != BookingStatus.CONFIRMED) {
            return ResponseEntity.badRequest().body(Map.of("message", "Token không hợp lệ hoặc không tồn tại"));
        }
        if (!booking.getEvent().getId().equals(eventId)) {
            throw new BadRequestException("Vé không thuộc sự kiện đã chọn");
        }
        if (booking.getTotalAmount().signum() > 0
                && (booking.getPayment() == null || booking.getPayment().getStatus() != PaymentStatus.SUCCESS)) {
            throw new BadRequestException("Vé chưa có giao dịch thanh toán hợp lệ");
        }

        int ticketNumber = BookingCheckIn.tokens(booking).indexOf(token) + 1;
        if (ticketNumber == 0) throw new BadRequestException("Mã vé không hợp lệ");
        String checkedInTokens = booking.getCheckedInTicketTokens();
        // Older orders tracked check-in for the whole booking.
        if (BookingCheckIn.isLegacy(booking)) {
            return ResponseEntity.badRequest().body(Map.of("message", "Đơn này đã được check-in theo phiên bản trước"));
        }
        List<String> usedTokens = checkedInTokens == null
                ? new ArrayList<>() : new ArrayList<>(List.of(checkedInTokens.split(",")));
        if (usedTokens.contains(token)) {
            return ResponseEntity.badRequest().body(Map.of("message", "Vé này đã được check-in trước đó",
                    "code", "ALREADY_CHECKED_IN", "ticketNumber", String.valueOf(ticketNumber)));
        }
        usedTokens.add(token);
        booking.setCheckedInTicketTokens(String.join(",", usedTokens));
        booking.setIsCheckedIn(true);
        bookingRepository.save(booking);

        return ResponseEntity.ok(Map.of(
                "message", "Check-in thành công",
                "ticketNumber", String.valueOf(ticketNumber),
                "bookingCode", booking.getBookingCode(),
                "user", booking.getUser().getFullName(),
                "event", booking.getEvent().getTitle()
        ));
    }

    public record CheckInRequest(@NotBlank @Size(max = 100) String token) {}
    public record CheckInEvent(Long id, String title, java.time.LocalDateTime startTime) {}
}
