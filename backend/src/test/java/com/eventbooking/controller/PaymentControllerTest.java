package com.eventbooking.controller;

import com.eventbooking.entity.Booking;
import com.eventbooking.entity.Event;
import com.eventbooking.entity.Payment;
import com.eventbooking.entity.User;
import com.eventbooking.entity.enums.BookingStatus;
import com.eventbooking.repository.BookingRepository;
import com.eventbooking.repository.PaymentRepository;
import com.eventbooking.service.EmailService;
import com.eventbooking.service.PaymentService;
import com.eventbooking.service.QRCodeService;
import com.eventbooking.service.ZaloPayService;
import com.eventbooking.config.ZaloPayConfig;
import com.eventbooking.security.CustomUserDetails;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.security.access.AccessDeniedException;
import org.springframework.http.ResponseEntity;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.transaction.support.TransactionSynchronizationManager;
import org.springframework.web.client.RestClient;

import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.util.HexFormat;
import java.util.Map;
import java.util.Optional;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.*;

class PaymentControllerTest {

    private static final String APP_ID = "553";
    private static final String KEY2 = "sandbox-key-2";
    private static final String APP_TRANS_ID = "260101_123_0123456789ab";

    private Booking booking;
    private BookingRepository bookingRepository;
    private PaymentRepository paymentRepository;
    private PaymentController controller;
    private MockRestServiceServer queryServer;

    @BeforeEach
    void setUp() {
        ZaloPayConfig config = new ZaloPayConfig();
        ReflectionTestUtils.setField(config, "appId", APP_ID);
        ReflectionTestUtils.setField(config, "key1", "sandbox-key-1");
        ReflectionTestUtils.setField(config, "key2", KEY2);
        ReflectionTestUtils.setField(config, "callbackUrl", "https://example.test/api/payment/zalopay-callback");
        ReflectionTestUtils.setField(config, "createOrderUrl", "https://sandbox.example/createorder");
        ReflectionTestUtils.setField(config, "queryOrderUrl", "https://sandbox.example/query");
        ReflectionTestUtils.setField(config, "redirectUrl", "http://localhost:5173/payment-result?provider=zalopay");
        RestClient.Builder restClientBuilder = RestClient.builder();
        queryServer = MockRestServiceServer.bindTo(restClientBuilder).build();
        ZaloPayService zaloPayService = new ZaloPayService(config, new ObjectMapper(), restClientBuilder);

        bookingRepository = mock(BookingRepository.class);
        paymentRepository = mock(PaymentRepository.class);
        booking = Booking.builder()
                .id(123L)
                .bookingCode("BK123")
                .user(User.builder().id(7L).fullName("Test user").email("test@example.test").build())
                .event(Event.builder().title("Test event").status(com.eventbooking.entity.enums.EventStatus.PUBLISHED)
                        .startTime(com.eventbooking.service.EventRules.now().plusDays(1)).build())
                .bookingDate(com.eventbooking.service.EventRules.now())
                .totalTickets(1)
                .totalAmount(new BigDecimal("50000"))
                .status(BookingStatus.PENDING)
                .build();
        when(bookingRepository.findByIdForUpdate(123L)).thenReturn(Optional.of(booking));
        when(bookingRepository.findById(123L)).thenReturn(Optional.of(booking));
        when(bookingRepository.save(any(Booking.class))).thenAnswer(invocation -> invocation.getArgument(0));
        when(paymentRepository.save(any(Payment.class))).thenAnswer(invocation -> invocation.getArgument(0));

        var lifecycle = mock(com.eventbooking.service.BookingLifecycle.class);
        when(lifecycle.lock(123L)).thenReturn(booking);
        doAnswer(invocation -> {
            booking.setStatus(invocation.getArgument(1));
            return null;
        }).when(lifecycle).release(eq(booking), any());
        controller = new PaymentController(
                mock(PaymentService.class),
                zaloPayService,
                new ObjectMapper(),
                bookingRepository,
                paymentRepository,
                mock(QRCodeService.class),
                mock(EmailService.class), lifecycle);
        TransactionSynchronizationManager.initSynchronization();
    }

    @AfterEach
    void clearTransactionSynchronization() {
        if (TransactionSynchronizationManager.isSynchronizationActive()) {
            TransactionSynchronizationManager.clearSynchronization();
        }
    }

    @Test
    void callbackConfirmsPaymentOnlyOnce() throws Exception {
        Map<String, Object> callback = callbackData(50000);

        ResponseEntity<Map<String, Object>> first = controller.zaloPayCallback(callback);
        ResponseEntity<Map<String, Object>> duplicate = controller.zaloPayCallback(callback);

        assertEquals(1, first.getBody().get("return_code"));
        assertEquals(1, duplicate.getBody().get("return_code"));
        assertEquals(BookingStatus.CONFIRMED, booking.getStatus());
        assertEquals("ZALOPAY", booking.getPayment().getPaymentMethod().name());
        verify(paymentRepository, times(1)).save(any(Payment.class));
    }

    @Test
    void callbackWithWrongAmountDoesNotConfirmBooking() throws Exception {
        ResponseEntity<Map<String, Object>> response = controller.zaloPayCallback(callbackData(50001));

        assertEquals(2, response.getBody().get("return_code"));
        assertEquals(BookingStatus.PENDING, booking.getStatus());
        verify(paymentRepository, never()).save(any(Payment.class));
    }

    @Test
    void callbackAtExpiredDeadlineRecordsOneRefundAndDoesNotIssueQr() throws Exception {
        booking.setExpiresAt(com.eventbooking.service.EventRules.now().minusSeconds(1));
        Map<String, Object> callback = callbackData(50000);
        assertEquals(1, controller.zaloPayCallback(callback).getBody().get("return_code"));
        assertEquals(1, controller.zaloPayCallback(callback).getBody().get("return_code"));
        assertEquals(BookingStatus.EXPIRED, booking.getStatus());
        assertEquals(com.eventbooking.entity.enums.PaymentStatus.REFUND_PENDING, booking.getPayment().getStatus());
        org.junit.jupiter.api.Assertions.assertNull(booking.getQrSecretToken());
        verify(paymentRepository).save(any(Payment.class));
    }

    @Test
    void callbackWithInvalidMacIsRejected() {
        ResponseEntity<Map<String, Object>> response = controller.zaloPayCallback(
                Map.of("data", "{}", "mac", "invalid", "type", 1));

        assertEquals(2, response.getBody().get("return_code"));
        assertEquals(BookingStatus.PENDING, booking.getStatus());
        verify(paymentRepository, never()).save(any(Payment.class));
    }

    @Test
    void signedRedirectUsesQueryApiBeforeConfirmingPayment() throws Exception {
        queryServer.expect(requestTo("https://sandbox.example/query"))
                .andRespond(withSuccess(
                        "{\"return_code\":1,\"return_message\":\"SUCCESS\",\"is_processing\":false,"
                                + "\"amount\":50000,\"zp_trans_id\":123456789}",
                        org.springframework.http.MediaType.APPLICATION_JSON));

        ResponseEntity<Map<String, String>> response = controller.zaloPayReturn(redirectParams());

        assertEquals("SUCCESS", response.getBody().get("status"));
        assertEquals(BookingStatus.CONFIRMED, booking.getStatus());
        queryServer.verify();
    }

    @Test
    void redirectStatusAndAmountAreNotUsedAsPaymentConfirmation() throws Exception {
        queryServer.expect(requestTo("https://sandbox.example/query"))
                .andRespond(withSuccess(
                        "{\"return_code\":1,\"return_message\":\"SUCCESS\",\"is_processing\":false,"
                                + "\"amount\":50000,\"zp_trans_id\":123456789}",
                        org.springframework.http.MediaType.APPLICATION_JSON));

        ResponseEntity<Map<String, String>> response =
                controller.zaloPayReturn(redirectParams("1", "0"));

        assertEquals("SUCCESS", response.getBody().get("status"));
        assertEquals(BookingStatus.CONFIRMED, booking.getStatus());
        queryServer.verify();
    }

    @Test
    void repeatedSuccessfulQueryRecoveryDoesNotCreateDuplicatePayment() throws Exception {
        queryServer.expect(requestTo("https://sandbox.example/query"))
                .andRespond(withSuccess(
                        "{\"return_code\":1,\"return_message\":\"SUCCESS\",\"is_processing\":false,"
                                + "\"amount\":50000,\"zp_trans_id\":123456789}",
                        org.springframework.http.MediaType.APPLICATION_JSON));

        ResponseEntity<Map<String, String>> first = controller.zaloPayReturn(redirectParams());
        String firstQrTokens = booking.getQrSecretToken();
        ResponseEntity<Map<String, String>> repeated = controller.zaloPayReturn(redirectParams());

        assertEquals("SUCCESS", first.getBody().get("status"));
        assertEquals("SUCCESS", repeated.getBody().get("status"));
        assertEquals(BookingStatus.CONFIRMED, booking.getStatus());
        assertEquals(firstQrTokens, booking.getQrSecretToken());
        verify(paymentRepository, times(1)).save(any(Payment.class));
        verify(bookingRepository).save(any(Booking.class));
        queryServer.verify();
    }

    @Test
    void pendingQueryDoesNotConfirmBooking() throws Exception {
        queryServer.expect(requestTo("https://sandbox.example/query"))
                .andRespond(withSuccess(
                        "{\"return_code\":3,\"return_message\":\"PROCESSING\",\"is_processing\":true}",
                        org.springframework.http.MediaType.APPLICATION_JSON));

        ResponseEntity<Map<String, String>> response = controller.zaloPayReturn(redirectParams());

        assertEquals("PENDING", response.getBody().get("status"));
        assertEquals(BookingStatus.PENDING, booking.getStatus());
        assertEquals(APP_TRANS_ID, booking.getZalopayTransactionId());
        verify(paymentRepository, never()).save(any(Payment.class));
        queryServer.verify();
    }

    @Test
    void providerFailureIsNotReportedAsPendingWhenProcessingFlagIsSet() throws Exception {
        booking.setZalopayTransactionId(APP_TRANS_ID);
        queryServer.expect(org.springframework.test.web.client.ExpectedCount.twice(),
                        requestTo("https://sandbox.example/query"))
                .andRespond(withSuccess(
                        "{\"return_code\":2,\"sub_return_code\":-267,\"is_processing\":true,\"zp_trans_id\":0}",
                        org.springframework.http.MediaType.APPLICATION_JSON));

        assertEquals("FAILED", controller.zaloPayReturn(redirectParams()).getBody().get("status"));
        var owner = new CustomUserDetails(booking.getUser());
        assertEquals("FAILED", controller.getPaymentResult(owner, booking.getId()).getBody().get("status"));
        assertEquals(BookingStatus.PENDING, booking.getStatus());
        verify(paymentRepository, never()).save(any(Payment.class));
        queryServer.verify();
    }

    @Test
    void resultLookupRequiresBookingOwner() {
        CustomUserDetails anotherUser = new CustomUserDetails(User.builder().id(8L).build());

        assertThrows(AccessDeniedException.class,
                () -> controller.getPaymentResult(anotherUser, 123L));
        verify(paymentRepository, never()).save(any(Payment.class));
    }

    @Test
    void resultLookupQueriesProviderAndReloadDoesNotDuplicatePayment() throws Exception {
        booking.setZalopayTransactionId(APP_TRANS_ID);
        queryServer.expect(requestTo("https://sandbox.example/query"))
                .andRespond(withSuccess(
                        "{\"return_code\":1,\"return_message\":\"SUCCESS\",\"is_processing\":false,"
                                + "\"amount\":50000,\"zp_trans_id\":123456789}",
                        org.springframework.http.MediaType.APPLICATION_JSON));
        CustomUserDetails owner = new CustomUserDetails(booking.getUser());

        ResponseEntity<Map<String, String>> first = controller.getPaymentResult(owner, 123L);
        ResponseEntity<Map<String, String>> reload = controller.getPaymentResult(owner, 123L);

        assertEquals("SUCCESS", first.getBody().get("status"));
        assertEquals("SUCCESS", reload.getBody().get("status"));
        assertEquals(BookingStatus.CONFIRMED, booking.getStatus());
        verify(paymentRepository, times(1)).save(any(Payment.class));
        queryServer.verify();
    }

    @Test
    void createOrderStoresTransactionReferenceForLaterResultLookup() throws Exception {
        queryServer.expect(requestTo("https://sandbox.example/createorder"))
                .andRespond(withSuccess(
                        "{\"return_code\":1,\"return_message\":\"SUCCESS\","
                                + "\"order_url\":\"https://sandbox.example/pay\"}",
                        org.springframework.http.MediaType.APPLICATION_JSON));

        ResponseEntity<Map<String, String>> response = controller.createZaloPayOrder(
                new CustomUserDetails(booking.getUser()), Map.of("bookingId", 123L));

        assertEquals(response.getBody().get("appTransId"), booking.getZalopayTransactionId());
        queryServer.verify();
    }

    private Map<String, String> redirectParams() throws Exception {
        return redirectParams("50000", "1");
    }

    private Map<String, String> redirectParams(String amount, String status) throws Exception {
        String appTransId = APP_TRANS_ID;
        String signatureData = String.join("|", APP_ID, appTransId, "38", "", amount, "0", status);
        return Map.of(
                "appid", APP_ID,
                "apptransid", appTransId,
                "pmcid", "38",
                "bankcode", "",
                "amount", amount,
                "discountamount", "0",
                "status", status,
                "checksum", hmac(KEY2, signatureData));
    }

    private Map<String, Object> callbackData(long amount) throws Exception {
        String data = "{\"app_id\":" + APP_ID + ",\"app_trans_id\":\"" + APP_TRANS_ID
                + "\",\"amount\":" + amount + ",\"zp_trans_id\":123456789}";
        return Map.of("data", data, "mac", hmac(KEY2, data), "type", 1);
    }

    private String hmac(String key, String data) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        return HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
    }
}
