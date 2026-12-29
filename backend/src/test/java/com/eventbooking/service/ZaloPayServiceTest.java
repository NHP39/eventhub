package com.eventbooking.service;

import com.eventbooking.config.ZaloPayConfig;
import com.eventbooking.entity.Booking;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.mock.http.client.MockClientHttpRequest;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.IOException;
import java.math.BigDecimal;
import java.nio.charset.StandardCharsets;
import java.net.URLDecoder;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.util.HexFormat;
import java.util.HashMap;
import java.util.Map;

import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.junit.jupiter.api.Assertions.*;

class ZaloPayServiceTest {

    private static final String APP_ID = "553";
    private static final String KEY1 = "sandbox-key-1";
    private static final String KEY2 = "sandbox-key-2";
    private static final String CREATE_ORDER_URL = "https://sandbox.example/createorder";
    private static final String QUERY_ORDER_URL = "https://sandbox.example/query";

    private ZaloPayService service;
    private ZaloPayConfig config;

    @BeforeEach
    void setUp() {
        config = new ZaloPayConfig();
        ReflectionTestUtils.setField(config, "appId", APP_ID);
        ReflectionTestUtils.setField(config, "key1", KEY1);
        ReflectionTestUtils.setField(config, "key2", KEY2);
        ReflectionTestUtils.setField(config, "callbackUrl", "https://example.test/api/payment/zalopay-callback");
        ReflectionTestUtils.setField(config, "createOrderUrl", CREATE_ORDER_URL);
        ReflectionTestUtils.setField(config, "queryOrderUrl", QUERY_ORDER_URL);
        ReflectionTestUtils.setField(config, "redirectUrl", "http://localhost:5173/payment-result?provider=zalopay");
        service = new ZaloPayService(config, new ObjectMapper(), RestClient.builder());
    }

    @Test
    void createsOrderWithSignedJsonAndReturnsGatewayUrl() throws IOException {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ZaloPayService orderService = new ZaloPayService(config, new ObjectMapper(), builder);
        server.expect(requestTo(CREATE_ORDER_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(request -> {
                    var body = new ObjectMapper().readTree(((MockClientHttpRequest) request).getBodyAsString());
                    assertEquals(Integer.parseInt(APP_ID), body.path("app_id").asInt());
                    assertEquals("50000", body.path("amount").asText());
                    assertEquals("https://example.test/api/payment/zalopay-callback",
                            body.path("callback_url").asText());
                    assertEquals("", body.path("bank_code").asText());
                    var embedData = new ObjectMapper().readTree(body.path("embed_data").asText());
                    assertEquals(0, embedData.path("preferred_payment_method").size());
                    assertEquals("http://localhost:5173/payment-result?provider=zalopay&bookingId=123",
                            embedData.path("redirecturl").asText());
                    assertEquals(hmac(KEY1, String.join("|",
                            body.path("app_id").asText(), body.path("app_trans_id").asText(),
                            body.path("app_user").asText(), body.path("amount").asText(),
                            body.path("app_time").asText(), body.path("embed_data").asText(),
                            body.path("item").asText())), body.path("mac").asText());
                })
                .andRespond(withSuccess(
                        "{\"return_code\":1,\"order_url\":\"https://gateway.example/order\"}",
                        MediaType.APPLICATION_JSON));

        ZaloPayService.PaymentLink result = orderService.createOrder(Booking.builder()
                .id(123L)
                .bookingCode("BK123")
                .totalAmount(new BigDecimal("50000"))
                .build());

        assertEquals("https://gateway.example/order", result.paymentUrl());
        assertEquals(123L, orderService.bookingIdFromAppTransId(result.appTransId()));
        server.verify();
    }

    @Test
    void rejectsQrPayloadReturnedAsOrderUrl() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ZaloPayService orderService = new ZaloPayService(config, new ObjectMapper(), builder);
        server.expect(requestTo(CREATE_ORDER_URL))
                .andRespond(withSuccess(
                        "{\"return_code\":1,\"order_url\":\"000201010212\"}",
                        MediaType.APPLICATION_JSON));

        IllegalStateException exception = assertThrows(IllegalStateException.class,
                () -> orderService.createOrder(Booking.builder()
                        .id(123L)
                        .bookingCode("BK123")
                        .totalAmount(new BigDecimal("50000"))
                        .build()));

        assertTrue(exception.getMessage().contains("HTTPS"));
        server.verify();
    }

    @Test
    void queriesOrderWithV2SignatureAndParsesStatus() throws IOException {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        ZaloPayService queryService = new ZaloPayService(config, new ObjectMapper(), builder);
        String appTransId = "260101_123_0123456789ab";
        server.expect(requestTo(QUERY_ORDER_URL))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_JSON))
                .andExpect(request -> {
                    var body = new ObjectMapper().readTree(((MockClientHttpRequest) request).getBodyAsString());
                    assertEquals(Integer.parseInt(APP_ID), body.path("app_id").asInt());
                    assertEquals(appTransId, body.path("app_trans_id").asText());
                    assertEquals(hmac(KEY1, String.join("|", APP_ID, appTransId, KEY1)),
                            body.path("mac").asText());
                })
                .andRespond(withSuccess(
                        "{\"return_code\":1,\"return_message\":\"SUCCESS\",\"is_processing\":false,"
                                + "\"amount\":50000,\"zp_trans_id\":123456789}",
                        MediaType.APPLICATION_JSON));

        ZaloPayService.QueryOrderResult result = queryService.queryOrderStatus(appTransId);

        assertEquals(1, result.returnCode());
        assertEquals(50000L, result.amount());
        assertEquals(123456789L, result.zpTransId());
        server.verify();
    }

    @Test
    void appTransIdContainsBookingIdAndCanBeParsed() {
        var booking = Booking.builder().id(123L).bookingCode("BK123").bookingDate(java.time.LocalDateTime.now()).build();
        String appTransId = service.createAppTransId(booking);
        assertEquals(appTransId, service.createAppTransId(booking));

        assertTrue(appTransId.matches("\\d{6}_123_[0-9a-f]{12}"));
        assertTrue(appTransId.length() <= 40);
        assertEquals(123L, service.bookingIdFromAppTransId(appTransId));
    }

    @Test
    void callbackMacMustMatchExactSignedData() throws Exception {
        String data = "{\"apptransid\":\"260101_123_0123456789ab\"}";
        String mac = hmac(KEY2, data);

        assertTrue(service.validateCallbackMac(data, mac));
        assertFalse(service.validateCallbackMac(data + " ", mac));
        assertFalse(service.validateCallbackMac(data, "invalid"));
    }

    @Test
    void redirectChecksumCoversPaymentFields() throws Exception {
        Map<String, String> params = new HashMap<>();
        params.put("appid", APP_ID);
        params.put("apptransid", "260101_123_0123456789ab");
        params.put("pmcid", "38");
        params.put("bankcode", "zalopayapp");
        params.put("amount", "50000");
        params.put("discountamount", "0");
        params.put("status", "1");
        params.put("checksum", hmac(KEY2, String.join("|",
                params.get("appid"), params.get("apptransid"), params.get("pmcid"), params.get("bankcode"),
                params.get("amount"), params.get("discountamount"), params.get("status"))));

        assertTrue(service.validateRedirect(params));
        params.put("amount", "1");
        assertFalse(service.validateRedirect(params));
    }

    @Test
    void rejectsMalformedTransactionReferences() {
        assertThrows(IllegalArgumentException.class,
                () -> service.bookingIdFromAppTransId("123_456"));
    }

    private String hmac(String key, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException | InvalidKeyException ex) {
            throw new IllegalStateException(ex);
        }
    }
}
