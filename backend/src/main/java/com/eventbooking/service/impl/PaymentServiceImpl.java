package com.eventbooking.service.impl;

import com.eventbooking.dto.request.PaymentRequest;
import com.eventbooking.dto.response.PaymentResponse;
import com.eventbooking.entity.Booking;
import com.eventbooking.entity.Payment;
import com.eventbooking.entity.enums.BookingStatus;
import com.eventbooking.entity.enums.PaymentStatus;
import com.eventbooking.exception.BadRequestException;
import com.eventbooking.exception.ResourceNotFoundException;
import com.eventbooking.mapper.PaymentMapper;
import com.eventbooking.repository.EventCancellationRequestRepository;
import com.eventbooking.entity.enums.EventCancelStatus;
import com.eventbooking.service.BookingLifecycle;
import com.eventbooking.service.EventRules;
import com.eventbooking.repository.PaymentRepository;
import com.eventbooking.security.SecurityUtils;
import com.eventbooking.service.PaymentService;
import com.eventbooking.dto.response.PageResponse;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.LocalDateTime;
import java.util.UUID;

/**
 * Dịch vụ xử lý nghiệp vụ thanh toán vé sự kiện.
 */
@Service
public class PaymentServiceImpl implements PaymentService {

    private final PaymentRepository paymentRepository;
    private final BookingLifecycle lifecycle;
    private final EventCancellationRequestRepository cancellations;
    private final PaymentMapper paymentMapper;
    private final SecurityUtils securityUtils;

    public PaymentServiceImpl(PaymentRepository paymentRepository,
                             BookingLifecycle lifecycle, EventCancellationRequestRepository cancellations,
                             PaymentMapper paymentMapper,
                             SecurityUtils securityUtils) {
        this.paymentRepository = paymentRepository;
        this.lifecycle = lifecycle;
        this.cancellations = cancellations;
        this.paymentMapper = paymentMapper;
        this.securityUtils = securityUtils;
    }

    @Override
    public PaymentResponse processPayment(Long userId, PaymentRequest request) {
        throw new BadRequestException("Đơn trả phí chỉ được thanh toán qua ZaloPay Sandbox");
    }

    @Override
    @Transactional
    public PaymentResponse confirmRefund(Long paymentId, Long adminId, String evidence, boolean simulated) {
        Long bookingId = paymentRepository.findBookingId(paymentId)
                .orElseThrow(() -> new ResourceNotFoundException("Payment", "id", paymentId));
        Booking booking = lifecycle.lock(bookingId);
        if (booking == null || booking.getPayment() == null) {
            throw new ResourceNotFoundException("Payment", "id", paymentId);
        }
        Payment payment = booking.getPayment();
        if (payment.getStatus() == PaymentStatus.REFUNDED) {
            if (evidence.strip().equals(payment.getRefundEvidence()) && Boolean.valueOf(simulated).equals(payment.getRefundSimulated())) {
                return paymentMapper.toResponse(payment);
            }
            throw new BadRequestException("Giao dịch đã được xác nhận hoàn tiền");
        }
        if (payment.getStatus() != PaymentStatus.REFUND_PENDING) {
            throw new BadRequestException("Giao dịch không ở trạng thái chờ hoàn tiền");
        }
        payment.setStatus(PaymentStatus.REFUNDED);
        payment.setRefundAt(EventRules.now().truncatedTo(java.time.temporal.ChronoUnit.MICROS));
        payment.setRefundById(adminId);
        payment.setRefundEvidence(evidence.strip());
        payment.setRefundSimulated(simulated);

        Long eventId = booking.getEvent().getId();
        if (!paymentRepository.existsByBookingEventIdAndStatus(eventId, PaymentStatus.REFUND_PENDING)) {
            cancellations.findByEventIdAndStatus(eventId, EventCancelStatus.REFUND_PENDING)
                    .ifPresent(request -> {
                        request.setStatus(EventCancelStatus.REFUND_COMPLETED);
                        request.setProcessedAt(EventRules.now());
                    });
        }
        return paymentMapper.toResponse(payment);
    }
    /**
     * Lấy chi tiết thông tin giao dịch dựa trên ID của đơn đặt vé.
     */
    @Override
    @Transactional(readOnly = true)
    public PaymentResponse getPaymentByBookingId(Long bookingId) {
        Payment payment = paymentRepository.findByBookingId(bookingId)
                .orElseThrow(() -> new ResourceNotFoundException("Payment", "bookingId", bookingId));
        Booking booking = payment.getBooking();
        Long userId = securityUtils.getCurrentUserId();
        boolean ownsEvent = securityUtils.isCurrentUserManager() && booking.getEvent().getManager() != null
                && booking.getEvent().getManager().getId().equals(userId);
        if (!booking.getUser().getId().equals(userId) && !ownsEvent && !securityUtils.isCurrentUserAdmin()) {
            throw new AccessDeniedException("Bạn không có quyền xem giao dịch này");
        }
        return paymentMapper.toResponse(payment);
    }

    @Override
    @Transactional(readOnly = true)
    public PageResponse<PaymentResponse> getAllPayments(int page, int size) {
        Page<Payment> pages = paymentRepository.findAll(PageRequest.of(page, size, Sort.by("paymentDate").descending()));
        
        return PageResponse.<PaymentResponse>builder()
                .content(pages.getContent().stream().map(paymentMapper::toResponse).toList())
                .page(pages.getNumber())
                .size(pages.getSize())
                .totalElements(pages.getTotalElements())
                .totalPages(pages.getTotalPages())
                .last(pages.isLast())
                .build();
    }
}
