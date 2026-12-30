package com.eventbooking.service.impl;

import com.eventbooking.dto.request.CreateEventCancellationRequest;
import com.eventbooking.dto.response.EventCancellationResponse;
import com.eventbooking.dto.response.PageResponse;
import com.eventbooking.entity.Booking;
import com.eventbooking.entity.Event;
import com.eventbooking.entity.EventCancellationRequest;
import com.eventbooking.entity.Payment;
import com.eventbooking.entity.enums.BookingStatus;
import com.eventbooking.entity.enums.EventCancelStatus;
import com.eventbooking.entity.enums.EventStatus;
import com.eventbooking.entity.enums.PaymentStatus;
import com.eventbooking.exception.BadRequestException;
import com.eventbooking.exception.ResourceNotFoundException;
import com.eventbooking.repository.BookingRepository;
import com.eventbooking.repository.EventCancellationRequestRepository;
import com.eventbooking.repository.EventRepository;
import com.eventbooking.repository.PaymentRepository;
import com.eventbooking.service.EmailService;
import com.eventbooking.service.BookingLifecycle;
import com.eventbooking.service.EventRules;
import com.eventbooking.security.SecurityUtils;
import org.springframework.security.access.AccessDeniedException;
import com.eventbooking.service.EventCancellationService;
import lombok.RequiredArgsConstructor;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

@Service
@RequiredArgsConstructor
public class EventCancellationServiceImpl implements EventCancellationService {

    private final EventCancellationRequestRepository cancelReqRepo;
    private final EventRepository eventRepository;
    private final BookingRepository bookingRepository;
    private final PaymentRepository paymentRepository;
    private final EmailService emailService;
    private final BookingLifecycle lifecycle;
    private final SecurityUtils security;

    private EventCancellationResponse mapToDto(EventCancellationRequest req) {
        return EventCancellationResponse.builder()
                .id(req.getId())
                .eventId(req.getEvent().getId())
                .eventTitle(req.getEvent().getTitle())
                .reason(req.getReason())
                .totalTicketsSold(req.getTotalTicketsSold())
                .totalRefundAmount(req.getTotalRefundAmount())
                .status(req.getStatus().name())
                .adminNote(req.getAdminNote())
                .requestedAt(req.getRequestedAt())
                .processedAt(req.getProcessedAt())
                .build();
    }

    @Override
    @Transactional(readOnly = true)
    public Map<String, Object> getCancellationStats(Long eventId) {
        Event event = eventRepository.findById(eventId).orElseThrow(() -> new ResourceNotFoundException("Sự kiện không tồn tại"));
        ensureOwner(event, security.getCurrentUserId());
        List<Booking> confirmedBookings = bookingRepository.findByEventIdAndStatusIn(eventId, List.of(BookingStatus.CONFIRMED));
        long tickets = 0;
        BigDecimal amount = BigDecimal.ZERO;
        for (Booking b : confirmedBookings) {
            tickets += b.getTotalTickets();
            Payment payment = b.getPayment();
            if (payment != null && payment.getStatus() == PaymentStatus.SUCCESS) {
                amount = amount.add(payment.getAmount());
            }
        }
        Map<String, Object> map = new HashMap<>();
        map.put("totalTicketsSold", tickets);
        map.put("totalRefundAmount", amount);
        return map;
    }

    @Override
    @Transactional
    public EventCancellationResponse requestCancellation(Long actorId, CreateEventCancellationRequest request) {
        Event event = lockEvent(request.getEventId());
        ensureOwner(event, actorId);
        ensureCancellable(event);
        for (var status : List.of(EventCancelStatus.PENDING, EventCancelStatus.APPROVED)) {
            var existing = cancelReqRepo.findByEventIdAndStatus(event.getId(), status);
            if (existing.isPresent()) return mapToDto(existing.get());
        }
        Map<String, Object> stats = getCancellationStats(event.getId());
        EventCancellationRequest req = EventCancellationRequest.builder()
                .event(event)
                .reason(request.getReason().strip())
                .totalTicketsSold((Long) stats.get("totalTicketsSold"))
                .totalRefundAmount((BigDecimal) stats.get("totalRefundAmount"))
                .status(EventCancelStatus.PENDING)
                .build();
        cancelReqRepo.save(req);
        return mapToDto(req);
    }

    @Override
    @Transactional
    public EventCancellationResponse reviewRequest(Long requestId, boolean approved, String adminNote) {
        EventCancellationRequest req = lockRequest(requestId);
        EventCancelStatus next = approved ? EventCancelStatus.APPROVED : EventCancelStatus.REJECTED;
        if (req.getStatus() == next) return mapToDto(req);
        if (req.getStatus() != EventCancelStatus.PENDING) throw new BadRequestException("Yêu cầu đã qua bước chờ duyệt");
        if (!approved && (adminNote == null || adminNote.isBlank())) {
            throw new BadRequestException("Vui lòng nhập lý do từ chối");
        }
        if (approved) ensureCancellable(req.getEvent());
        req.setStatus(next);
        req.setAdminNote(adminNote);
        req.setProcessedAt(EventRules.now());
        return mapToDto(req);
    }

    @Override
    @Transactional
    public EventCancellationResponse executeRefund(Long actorId, Long requestId) {
        EventCancellationRequest req = lockRequest(requestId);
        Event event = req.getEvent();
        ensureOwner(event, actorId);
        if (req.getStatus() == EventCancelStatus.CANCELLED || req.getStatus() == EventCancelStatus.REFUND_PENDING
                || req.getStatus() == EventCancelStatus.REFUND_COMPLETED) {
            return mapToDto(req);
        }
        if (req.getStatus() != EventCancelStatus.APPROVED) throw new BadRequestException("Yêu cầu hủy chưa được duyệt");
        ensureCancellable(event);
        event.setStatus(EventStatus.CANCELLED);

        long confirmedCount = 0;
        BigDecimal refundAmount = BigDecimal.ZERO;
        for (Booking booking : bookingRepository.findByEventIdAndStatusIn(event.getId(), List.of(BookingStatus.PENDING, BookingStatus.CONFIRMED))) {
            if (booking.getStatus() == BookingStatus.PENDING) {
                lifecycle.release(booking, BookingStatus.CANCELLED);
            } else {
                confirmedCount += booking.getTotalTickets();
                booking.setStatus(BookingStatus.CANCELLED);
                Payment payment = booking.getPayment();
                if (payment != null && payment.getStatus() == PaymentStatus.SUCCESS) {
                    payment.setStatus(PaymentStatus.REFUND_PENDING);
                    refundAmount = refundAmount.add(payment.getAmount());
                }
            }
            String email = booking.getUser().getEmail();
            String name = booking.getUser().getFullName();
            String title = event.getTitle();
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
                        @Override
                        public void afterCommit() { emailService.sendCancellationEmail(email, name, title); }
                    });
        }
        req.setTotalTicketsSold(confirmedCount);
        req.setTotalRefundAmount(refundAmount);
        req.setStatus(paymentRepository.existsByBookingEventIdAndStatus(event.getId(), PaymentStatus.REFUND_PENDING)
                ? EventCancelStatus.REFUND_PENDING : EventCancelStatus.CANCELLED);
        req.setProcessedAt(EventRules.now());
        return mapToDto(req);
    }

    private Event lockEvent(Long id) {
        return eventRepository.findByIdForUpdate(id).orElseThrow(() -> new ResourceNotFoundException("Sự kiện không tồn tại"));
    }

    private EventCancellationRequest lockRequest(Long id) {
        Long eventId = cancelReqRepo.findEventId(id).orElseThrow(() -> new ResourceNotFoundException("Yêu cầu không tồn tại"));
        lockEvent(eventId);
        return cancelReqRepo.findByIdForUpdate(id).orElseThrow();
    }

    private void ensureOwner(Event event, Long actorId) {
        if (!security.isCurrentUserAdmin() && (event.getManager() == null || !event.getManager().getId().equals(actorId))) {
            throw new AccessDeniedException("Bạn không có quyền hủy sự kiện này");
        }
    }

    private void ensureCancellable(Event event) {
        if (event.getStatus() == EventStatus.CANCELLED || event.getStatus() == EventStatus.COMPLETED
                || !EventRules.now().isBefore(event.getEndTime())) {
            throw new BadRequestException("Sự kiện đã hủy hoặc đã kết thúc");
        }
        if (bookingRepository.existsByEventIdAndIsCheckedInTrue(event.getId())) {
            throw new BadRequestException("Không thể hủy sự kiện đã có lượt check-in");
        }
    }
    @Override
    @Transactional(readOnly = true)
    public PageResponse<EventCancellationResponse> getRequests(int page, int size, String status) {
        PageRequest pageRequest = PageRequest.of(page, size, Sort.by("requestedAt").descending());
        Page<EventCancellationRequest> pages;
        EventCancelStatus state = status == null || status.isBlank() ? null : EventCancelStatus.valueOf(status);
        if (security.isCurrentUserManager()) {
            Long managerId = security.getCurrentUserId();
            pages = state == null ? cancelReqRepo.findByEventManagerId(managerId, pageRequest)
                    : cancelReqRepo.findByEventManagerIdAndStatus(managerId, state, pageRequest);
        } else {
            pages = state == null ? cancelReqRepo.findAll(pageRequest) : cancelReqRepo.findByStatus(state, pageRequest);
        }
        List<EventCancellationResponse> list = pages.getContent().stream()
                .map(this::mapToDto)
                .collect(Collectors.toList());

        return PageResponse.<EventCancellationResponse>builder()
                .content(list)
                .page(pages.getNumber())
                .size(pages.getSize())
                .totalElements(pages.getTotalElements())
                .totalPages(pages.getTotalPages())
                .last(pages.isLast())
                .build();
    }
}
