package com.eventbooking.controller;

import com.eventbooking.dto.request.PaymentRequest;
import com.eventbooking.dto.response.PaymentResponse;
import com.eventbooking.exception.BadRequestException;
import com.eventbooking.exception.ResourceNotFoundException;
import com.eventbooking.security.CustomUserDetails;
import com.eventbooking.service.PaymentService;
import com.eventbooking.service.ZaloPayService;
import com.eventbooking.entity.Booking;
import com.eventbooking.entity.enums.BookingStatus;
import com.eventbooking.entity.enums.PaymentMethod;
import com.eventbooking.entity.enums.PaymentStatus;
import com.eventbooking.entity.Payment;
import com.eventbooking.repository.BookingRepository;
import com.eventbooking.repository.PaymentRepository;
import com.eventbooking.dto.response.PageResponse;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.validation.Valid;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionSynchronization;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.bind.annotation.*;

import java.math.BigDecimal;
import java.time.LocalDateTime;
import java.util.List;
import java.util.Map;
import java.util.Optional;

@RestController
@RequestMapping("/api/payment")
public class PaymentController {
    private final com.eventbooking.service.BookingLifecycle lifecycle;

    private final PaymentService paymentService;
    private final ZaloPayService zaloPayService;
    private final ObjectMapper objectMapper;
    private final BookingRepository bookingRepository;
    private final PaymentRepository paymentRepository;
    private final com.eventbooking.service.QRCodeService qrCodeService;
    private final com.eventbooking.service.EmailService emailService;

    public PaymentController(PaymentService paymentService, ZaloPayService zaloPayService,
                            ObjectMapper objectMapper,
                            BookingRepository bookingRepository, PaymentRepository paymentRepository,
                            com.eventbooking.service.QRCodeService qrCodeService, com.eventbooking.service.EmailService emailService,
                            com.eventbooking.service.BookingLifecycle lifecycle) {
        this.paymentService = paymentService;
        this.zaloPayService = zaloPayService;
        this.objectMapper = objectMapper;
        this.bookingRepository = bookingRepository;
        this.paymentRepository = paymentRepository;
        this.qrCodeService = qrCodeService;
        this.emailService = emailService;
        this.lifecycle = lifecycle;
    }

    @PostMapping("/create-zalopay-order")
    @Transactional
    public ResponseEntity<Map<String, String>> createZaloPayOrder(
            @AuthenticationPrincipal CustomUserDetails userDetails,
            @RequestBody Map<String, Long> request) {
        Long bookingId = request.get("bookingId");
        if (bookingId == null) {
            throw new BadRequestException("Thiếu mã đơn đặt vé");
        }
        
        Booking booking = lifecycle.lock(bookingId);
        if (booking == null) throw new ResourceNotFoundException("Booking", "id", bookingId);

        if (!booking.getUser().getId().equals(userDetails.getId())) {
            throw new AccessDeniedException("Bạn không có quyền thanh toán đơn này");
        }

        if (!com.eventbooking.service.BookingLifecycle.canPay(booking, com.eventbooking.service.EventRules.now())
                || booking.getTotalAmount().signum() <= 0) {
            throw new BadRequestException("Đơn đặt vé không còn hiệu lực thanh toán");
        }
        if (booking.getZalopayPaymentUrl() != null && booking.getZalopayTransactionId() != null) {
            return ResponseEntity.ok(Map.of("paymentUrl", booking.getZalopayPaymentUrl(), "appTransId", booking.getZalopayTransactionId()));
        }
        if (booking.getZalopayTransactionId() != null) {
            throw new BadRequestException("Đơn đã có giao dịch ZaloPay. Vui lòng kiểm tra kết quả thanh toán");
        }

        ZaloPayService.PaymentLink paymentLink = zaloPayService.createOrder(booking);
        booking.setZalopayTransactionId(paymentLink.appTransId());
        booking.setZalopayPaymentUrl(paymentLink.paymentUrl());
        bookingRepository.save(booking);
        return ResponseEntity.ok(Map.of(
                "paymentUrl", paymentLink.paymentUrl(),
                "appTransId", paymentLink.appTransId()));
    }

    @PostMapping("/zalopay-callback")
    @Transactional
    public ResponseEntity<Map<String, Object>> zaloPayCallback(@RequestBody Map<String, Object> callback) {
        Object dataValue = callback.get("data");
        Object macValue = callback.get("mac");
        Object typeValue = callback.get("type");
        if (!(dataValue instanceof String data) || !(macValue instanceof String mac)
                || !(typeValue instanceof Number type) || type.intValue() != 1) {
            return callbackResponse(2, "Invalid callback");
        }
        if (!zaloPayService.validateCallbackMac(data, mac)) {
            return callbackResponse(2, "Invalid callback MAC");
        }

        JsonNode transaction;
        try {
            transaction = objectMapper.readTree(data);
        } catch (JsonProcessingException ex) {
            return callbackResponse(2, "Invalid callback data");
        }

        String appId = transaction.path("app_id").asText();
        String appTransId = transaction.path("app_trans_id").asText();
        String providerTransactionId = transaction.path("zp_trans_id").asText();
        long amount = transaction.path("amount").asLong(-1);
        long bookingId;
        try {
            bookingId = zaloPayService.bookingIdFromAppTransId(appTransId);
        } catch (IllegalArgumentException ex) {
            return callbackResponse(2, "Invalid transaction reference");
        }

        if (!zaloPayService.isConfiguredAppId(appId) || amount <= 0 || providerTransactionId.isBlank()) {
            return callbackResponse(2, "Callback order details do not match");
        }

        PaymentConfirmation confirmation = confirmZaloPayPayment(
                bookingId, appTransId, amount, providerTransactionId, transaction.path("server_time").asLong(0));
        if (!confirmation.success()) {
            return callbackResponse(2, "Callback order details do not match");
        }
        return callbackResponse(1, "Success");
    }

    @GetMapping("/zalopay-return")
    @Transactional
    public ResponseEntity<Map<String, String>> zaloPayReturn(@RequestParam Map<String, String> params) {
        if (!zaloPayService.validateRedirect(params)) {
            return failedPayment(null);
        }

        String appTransId = params.get("apptransid");
        long bookingId;
        try {
            bookingId = zaloPayService.bookingIdFromAppTransId(appTransId);
        } catch (IllegalArgumentException ex) {
            return failedPayment(null);
        }

        if (lifecycle.lock(bookingId) == null) return failedPayment(null, bookingId);
        Optional<PaymentConfirmation> existingConfirmation =
                existingZaloPayConfirmation(bookingId, appTransId);
        if (existingConfirmation.isPresent()) {
            return successfulPayment(existingConfirmation.get());
        }

        ZaloPayService.QueryOrderResult orderStatus = zaloPayService.queryOrderStatus(appTransId);
        if (orderStatus.returnCode() == 3) {
            existingConfirmation = existingZaloPayConfirmation(bookingId, appTransId);
            if (existingConfirmation.isPresent()) {
                return successfulPayment(existingConfirmation.get());
            }
            if (!rememberZaloPayTransaction(bookingId, appTransId)) {
                return failedPayment(null, bookingId);
            }
            return pendingPayment(bookingId);
        }
        if (orderStatus.returnCode() != 1 || orderStatus.amount() == null
                || orderStatus.zpTransId() == null
                || orderStatus.zpTransId() <= 0) {
            existingConfirmation = existingZaloPayConfirmation(bookingId, appTransId);
            if (existingConfirmation.isPresent()) {
                return successfulPayment(existingConfirmation.get());
            }
            if (!rememberZaloPayTransaction(bookingId, appTransId)) {
                return failedPayment(null, bookingId);
            }
            return failedPayment(String.valueOf(orderStatus.returnCode()), bookingId);
        }

        PaymentConfirmation confirmation = confirmZaloPayPayment(
                bookingId, appTransId, orderStatus.amount(), String.valueOf(orderStatus.zpTransId()), orderStatus.serverTime());
        if (!confirmation.success()) {
            existingConfirmation = existingZaloPayConfirmation(bookingId, appTransId);
            return existingConfirmation.map(this::successfulPayment)
                    .orElseGet(() -> failedPayment(null, bookingId));
        }

        return successfulPayment(confirmation);
    }

    @GetMapping("/result")
    @Transactional
    public ResponseEntity<Map<String, String>> getPaymentResult(
            @AuthenticationPrincipal CustomUserDetails userDetails,
            @RequestParam long bookingId) {
        Booking booking = lifecycle.lock(bookingId);
        if (booking == null) throw new ResourceNotFoundException("Booking", "id", bookingId);

        if (userDetails == null || booking.getUser() == null
                || !booking.getUser().getId().equals(userDetails.getId())) {
            throw new AccessDeniedException("Bạn không có quyền xem giao dịch này");
        }

        Payment payment = booking.getPayment();
        if (payment != null && payment.getStatus() == PaymentStatus.SUCCESS) {
            return successfulPayment(booking.getId(), booking.getBookingCode(), payment.getTransactionId());
        }
        if (payment != null && (payment.getStatus() == PaymentStatus.REFUND_PENDING || payment.getStatus() == PaymentStatus.REFUNDED)) {
            return refundStatus(bookingId, payment.getStatus());
        }

        String appTransId = booking.getZalopayTransactionId();
        if (appTransId == null || !isTransactionForBooking(appTransId, bookingId)) {
            return failedPayment(null, bookingId);
        }

        Optional<PaymentConfirmation> existingConfirmation =
                existingZaloPayConfirmation(bookingId, appTransId);
        if (existingConfirmation.isPresent()) {
            return successfulPayment(existingConfirmation.get());
        }

        ZaloPayService.QueryOrderResult orderStatus = zaloPayService.queryOrderStatus(appTransId);
        if (orderStatus.returnCode() == 3) {
            return pendingPayment(bookingId);
        }
        if (orderStatus.returnCode() != 1 || orderStatus.amount() == null
                || orderStatus.zpTransId() == null || orderStatus.zpTransId() <= 0) {
            return failedPayment(String.valueOf(orderStatus.returnCode()), bookingId);
        }

        PaymentConfirmation confirmation = confirmZaloPayPayment(
                bookingId, appTransId, orderStatus.amount(), String.valueOf(orderStatus.zpTransId()), orderStatus.serverTime());
        if (!confirmation.success()) {
            return existingZaloPayConfirmation(bookingId, appTransId)
                    .map(this::successfulPayment)
                    .orElseGet(() -> failedPayment(null, bookingId));
        }
        return successfulPayment(confirmation);
    }

    private ResponseEntity<Map<String, String>> successfulPayment(PaymentConfirmation confirmation) {
        if (confirmation.refundStatus() != null) return refundStatus(confirmation.bookingId(), confirmation.refundStatus());
        return successfulPayment(
                confirmation.bookingId(), confirmation.bookingCode(), confirmation.appTransId());
    }

    private ResponseEntity<Map<String, String>> refundStatus(Long bookingId, PaymentStatus status) {
        return ResponseEntity.ok(Map.of("status", status.name(), "bookingId", String.valueOf(bookingId), "message",
                status == PaymentStatus.REFUNDED ? "Giao dịch đã được xác nhận hoàn tiền" : "Giao dịch đang chờ đối soát và hoàn tiền"));
    }

    private ResponseEntity<Map<String, String>> successfulPayment(
            Long bookingId, String bookingCode, String transactionId) {
        return ResponseEntity.ok(Map.of(
                "status", "SUCCESS",
                "message", "Thanh toán thành công",
                "bookingCode", bookingCode,
                "bookingId", String.valueOf(bookingId),
                "transactionId", transactionId == null ? "" : transactionId
        ));
    }

    private Optional<PaymentConfirmation> existingZaloPayConfirmation(long bookingId, String appTransId) {
        return bookingRepository.findById(bookingId)
                .filter(booking -> booking.getStatus() == BookingStatus.CONFIRMED
                        && booking.getPayment() != null
                        && booking.getPayment().getPaymentMethod() == PaymentMethod.ZALOPAY
                        && appTransId.equals(booking.getPayment().getTransactionId()))
                .map(booking -> PaymentConfirmation.confirmed(booking, appTransId));
    }

    private boolean rememberZaloPayTransaction(long bookingId, String appTransId) {
        Booking booking = lifecycle.lock(bookingId);
        if (booking == null || !com.eventbooking.service.BookingLifecycle.canPay(booking, com.eventbooking.service.EventRules.now())) {
            return false;
        }
        String storedTransactionId = booking.getZalopayTransactionId();
        if (storedTransactionId != null && !storedTransactionId.equals(appTransId)) {
            return false;
        }
        if (storedTransactionId == null) {
            booking.setZalopayTransactionId(appTransId);
            bookingRepository.save(booking);
        }
        return true;
    }

    private boolean isTransactionForBooking(String appTransId, long bookingId) {
        try {
            return zaloPayService.bookingIdFromAppTransId(appTransId) == bookingId;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    private ResponseEntity<Map<String, String>> pendingPayment(long bookingId) {
        return ResponseEntity.ok(Map.of(
                "status", "PENDING",
                "message", "ZaloPay đang xử lý giao dịch. Hệ thống sẽ kiểm tra lại trong giây lát.",
                "bookingId", String.valueOf(bookingId)
        ));
    }

    private PaymentConfirmation confirmZaloPayPayment(
            long bookingId, String appTransId, long amount, String providerTransactionId, Long serverTime) {
        Booking booking = lifecycle.lock(bookingId);
        if (booking == null || booking.getTotalAmount().compareTo(BigDecimal.valueOf(amount)) != 0) {
            return PaymentConfirmation.failed();
        }

        String storedTransactionId = booking.getZalopayTransactionId();
        if (storedTransactionId != null && !storedTransactionId.equals(appTransId)) {
            return PaymentConfirmation.failed();
        }

        Payment existing = booking.getPayment();
        if (existing != null && appTransId.equals(existing.getTransactionId())
                && (existing.getStatus() == PaymentStatus.REFUND_PENDING || existing.getStatus() == PaymentStatus.REFUNDED)) {
            return PaymentConfirmation.refund(booking, existing.getStatus());
        }
        var now = com.eventbooking.service.EventRules.now();
        var paidAt = serverTime != null && serverTime > 0
                ? LocalDateTime.ofInstant(java.time.Instant.ofEpochMilli(serverTime), com.eventbooking.service.EventRules.VIETNAM) : now;
        if (existing == null && (booking.getStatus() == BookingStatus.PENDING || booking.getStatus() == BookingStatus.CANCELLED
                || booking.getStatus() == BookingStatus.EXPIRED)) {
            if (storedTransactionId == null) {
                booking.setZalopayTransactionId(appTransId);
            }
            boolean valid = com.eventbooking.service.BookingLifecycle.canPay(booking, now)
                    && com.eventbooking.service.BookingLifecycle.canPay(booking, paidAt);
            if (!valid) lifecycle.release(booking, BookingStatus.EXPIRED);
            Payment payment = Payment.builder()
                    .booking(booking)
                    .amount(booking.getTotalAmount())
                    .paymentMethod(PaymentMethod.ZALOPAY)
                    .transactionId(appTransId)
                    .note(providerTransactionNote(providerTransactionId))
                    .status(valid ? PaymentStatus.SUCCESS : PaymentStatus.REFUND_PENDING)
                    .paymentDate(paidAt)
                    .build();
            paymentRepository.save(payment);
            booking.setPayment(payment);
            if (!valid) return PaymentConfirmation.refund(booking, payment.getStatus());

            booking.setStatus(BookingStatus.CONFIRMED);
            com.eventbooking.service.BookingLifecycle.issueQr(booking);
            List<String> qrTokens = List.of(booking.getQrSecretToken().split(","));
            bookingRepository.save(booking);
            sendTicketsAfterCommit(booking, qrTokens);
            return PaymentConfirmation.confirmed(booking, appTransId);
        }

        Payment payment = booking.getPayment();
        if (booking.getStatus() == BookingStatus.CONFIRMED && payment != null
                && payment.getPaymentMethod() == PaymentMethod.ZALOPAY
                && appTransId.equals(payment.getTransactionId())) {
            if (payment.getNote() == null && providerTransactionId != null) {
                payment.setNote(providerTransactionNote(providerTransactionId));
                paymentRepository.save(payment);
            }
            return PaymentConfirmation.confirmed(booking, appTransId);
        }
        return PaymentConfirmation.failed();
    }

    private String providerTransactionNote(String providerTransactionId) {
        return providerTransactionId == null ? null : "ZaloPay zptransid: " + providerTransactionId;
    }

    private ResponseEntity<Map<String, Object>> callbackResponse(int returnCode, String message) {
        return ResponseEntity.ok(Map.of("return_code", returnCode, "return_message", message));
    }

    private ResponseEntity<Map<String, String>> failedPayment(String responseCode) {
        return failedPayment(responseCode, null);
    }

    private ResponseEntity<Map<String, String>> failedPayment(String responseCode, Long bookingId) {
        java.util.HashMap<String, String> result = new java.util.HashMap<>();
        result.put("status", "FAILED");
        result.put("message", "Thanh toán thất bại hoặc bị hủy");
        result.put("responseCode", responseCode == null || "00".equals(responseCode) ? "99" : responseCode);
        if (bookingId != null) {
            result.put("bookingId", String.valueOf(bookingId));
        }
        return ResponseEntity.ok(result);
    }

    private record PaymentConfirmation(
            boolean success,
            String bookingCode,
            Long bookingId,
            String appTransId,
            PaymentStatus refundStatus) {

        private static PaymentConfirmation confirmed(Booking booking, String appTransId) {
            return new PaymentConfirmation(true, booking.getBookingCode(), booking.getId(), appTransId, null);
        }

        private static PaymentConfirmation refund(Booking booking, PaymentStatus status) {
            return new PaymentConfirmation(true, booking.getBookingCode(), booking.getId(), null, status);
        }

        private static PaymentConfirmation failed() {
            return new PaymentConfirmation(false, null, null, null, null);
        }
    }

    private void sendTicketsAfterCommit(Booking booking, List<String> qrTokens) {
        String email = booking.getUser().getEmail();
        String fullName = booking.getUser().getFullName();
        String bookingCode = booking.getBookingCode();
        String eventTitle = booking.getEvent().getTitle();
        LocalDateTime eventDate = booking.getEventDate();
        TransactionSynchronizationManager.registerSynchronization(new TransactionSynchronization() {
            @Override
            public void afterCommit() {
                for (int i = 0; i < qrTokens.size(); i++) {
                    byte[] qrImage = qrCodeService.generateQRCodeImage(qrTokens.get(i), 300, 300);
                    emailService.sendTicketEmail(email, fullName, bookingCode, eventTitle, eventDate,
                            qrImage, i + 1, qrTokens.size());
                }
            }
        });
    }

    @PostMapping
    public ResponseEntity<PaymentResponse> processPayment(
            @AuthenticationPrincipal CustomUserDetails userDetails,
            @Valid @RequestBody PaymentRequest request) {
        throw new BadRequestException("Đơn trả phí chỉ được thanh toán qua ZaloPay Sandbox");
    }

    @GetMapping("/booking/{bookingId}")
    public ResponseEntity<PaymentResponse> getPaymentByBookingId(@PathVariable Long bookingId) {
        return ResponseEntity.ok(paymentService.getPaymentByBookingId(bookingId));
    }

    @GetMapping("/all")
    @org.springframework.security.access.prepost.PreAuthorize("hasRole('ADMIN')")
    public ResponseEntity<PageResponse<PaymentResponse>> getAllPayments(
            @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size) {
        return ResponseEntity.ok(paymentService.getAllPayments(page, size));
    }

    @PostMapping("/{id}/confirm-refund")
    @org.springframework.security.access.prepost.PreAuthorize("hasRole('ADMIN')")
    public PaymentResponse confirmRefund(@PathVariable Long id, @AuthenticationPrincipal CustomUserDetails admin,
                                         @Valid @RequestBody RefundConfirmation body) {
        return paymentService.confirmRefund(id, admin.getId(), body.evidence(), body.simulated());
    }

    public record RefundConfirmation(
            @jakarta.validation.constraints.NotBlank @jakarta.validation.constraints.Size(max = 1000) String evidence,
            @jakarta.validation.constraints.NotNull Boolean simulated) {}
}
