package com.eventbooking.service;

import com.eventbooking.config.ZaloPayConfig;
import com.eventbooking.entity.Booking;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.annotation.JsonInclude;
import com.fasterxml.jackson.annotation.JsonProperty;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.fasterxml.jackson.databind.node.ObjectNode;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.net.URI;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.security.InvalidKeyException;
import java.security.NoSuchAlgorithmException;
import java.time.ZoneId;
import java.time.ZonedDateTime;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

@Service
public class ZaloPayService {

    private static final Logger log = LoggerFactory.getLogger(ZaloPayService.class);
    private static final ZoneId VIETNAM_ZONE = ZoneId.of("Asia/Ho_Chi_Minh");
    private static final DateTimeFormatter APP_TRANS_DATE = DateTimeFormatter.ofPattern("yyMMdd");
    private static final Pattern APP_TRANS_ID_PATTERN = Pattern.compile("^\\d{6}_([1-9]\\d*)_[0-9a-f]{12}$");

    private final ZaloPayConfig config;
    private final ObjectMapper objectMapper;
    private final RestClient restClient;

    public ZaloPayService(ZaloPayConfig config, ObjectMapper objectMapper, RestClient.Builder restClientBuilder) {
        this.config = config;
        this.objectMapper = objectMapper;
        this.restClient = restClientBuilder.build();
    }

    public PaymentLink createOrder(Booking booking) {
        ensureConfigured();
        long amount;
        try {
            amount = booking.getTotalAmount().longValueExact();
        } catch (ArithmeticException ex) {
            throw new IllegalArgumentException("Số tiền thanh toán phải là số nguyên VND", ex);
        }
        if (amount <= 0) {
            throw new IllegalArgumentException("Số tiền thanh toán phải lớn hơn 0");
        }

        int appId = parseAppId();
        String appTransId = booking.getZalopayTransactionId() != null ? booking.getZalopayTransactionId() : createAppTransId(booking);
        String appUser = "booking_" + booking.getId();
        long appTime = System.currentTimeMillis();
        long expiresInSeconds = booking.getExpiresAt() == null ? 900L : Math.clamp(
                java.time.Duration.between(EventRules.now(), booking.getExpiresAt()).toSeconds(), 300L, 900L);
        String embedData = toJson(Map.of(
                "redirecturl", buildRedirectUrl(booking.getId()),
                "preferred_payment_method", List.of()));
        String item = toJson(List.of(new Item(booking.getBookingCode(), "Event ticket booking", amount, 1)));

        String macData = String.join("|",
                String.valueOf(appId), appTransId, appUser, String.valueOf(amount), String.valueOf(appTime),
                embedData, item);
        CreateOrderRequest request = new CreateOrderRequest(
                appId,
                appUser,
                appTransId,
                appTime,
                expiresInSeconds,
                amount,
                "Event booking " + booking.getBookingCode(),
                config.getCallbackUrl(),
                item,
                embedData,
                hmacSha256(config.getKey1(), macData),
                "");

        if (log.isDebugEnabled()) {
            log.debug("ZaloPay v2/create request options: bank_code={}, preferred_payment_method={}",
                    request.bankCode(), preferredPaymentMethods(embedData));
            log.debug("ZaloPay callback_url: {}", request.callbackUrl());
        }

        String responseBody = restClient.post()
                .uri(config.getCreateOrderUrl())
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(String.class);

        if (log.isDebugEnabled()) {
            log.debug("ZaloPay v2/create sanitized response: {}", sanitizeCreateOrderResponse(responseBody));
        }

        CreateOrderResponse response = parseCreateOrderResponse(responseBody);

        if (response == null || response.returnCode() != 1 || response.orderUrl() == null
                || response.orderUrl().isBlank()) {
            String message = response == null ? "ZaloPay không trả về kết quả tạo đơn"
                    : "ZaloPay từ chối tạo đơn: " + response.returnMessage();
            throw new IllegalStateException(message);
        }
        if (!isSecureGatewayUrl(response.orderUrl())) {
            throw new IllegalStateException(
                    "ZaloPay trả về order_url không phải liên kết HTTPS hợp lệ; không thể chuyển hướng thanh toán.");
        }

        return new PaymentLink(response.orderUrl(), appTransId);
    }

    public QueryOrderResult queryOrderStatus(String appTransId) {
        ensureConfigured();
        int appId = parseAppId();
        String appIdValue = String.valueOf(appId);
        String macData = String.join("|", appIdValue, appTransId, config.getKey1());
        QueryOrderRequest request = new QueryOrderRequest(
                appId,
                appTransId,
                hmacSha256(config.getKey1(), macData));

        QueryOrderResponse response = restClient.post()
                .uri(config.getQueryOrderUrl())
                .contentType(MediaType.APPLICATION_JSON)
                .body(request)
                .retrieve()
                .body(QueryOrderResponse.class);

        if (response == null) {
            throw new IllegalStateException("ZaloPay không trả về kết quả tra cứu đơn hàng");
        }
        return new QueryOrderResult(
                response.returnCode(),
                response.returnMessage(),
                response.isProcessing(),
                response.amount(),
                response.zpTransId(), response.serverTime());
    }

    public boolean validateCallbackMac(String data, String mac) {
        return hasValidMac(config.getKey2(), data, mac);
    }

    public boolean validateRedirect(Map<String, String> params) {
        String appId = params.get("appid");
        String appTransId = params.get("apptransid");
        String pmcId = params.get("pmcid");
        String bankCode = params.getOrDefault("bankcode", "");
        String amount = params.get("amount");
        String discountAmount = params.get("discountamount");
        String status = params.get("status");
        String checksum = params.get("checksum");

        if (!config.getAppId().equals(appId) || appTransId == null || pmcId == null || amount == null
                || discountAmount == null || status == null) {
            return false;
        }

        String checksumData = String.join("|", appId, appTransId, pmcId, bankCode, amount, discountAmount, status);
        return hasValidMac(config.getKey2(), checksumData, checksum);
    }

    public boolean isConfiguredAppId(String appId) {
        return config.getAppId().equals(appId);
    }

    public long bookingIdFromAppTransId(String appTransId) {
        if (appTransId == null) {
            throw new IllegalArgumentException("Mã giao dịch ZaloPay không hợp lệ");
        }
        Matcher matcher = APP_TRANS_ID_PATTERN.matcher(appTransId);
        if (!matcher.matches()) {
            throw new IllegalArgumentException("Mã giao dịch ZaloPay không hợp lệ");
        }
        return Long.parseLong(matcher.group(1));
    }

    String createAppTransId(Booking booking) {
        var bookingDate = booking.getBookingDate() == null ? ZonedDateTime.now(VIETNAM_ZONE).toLocalDateTime() : booking.getBookingDate();
        String date = bookingDate.format(APP_TRANS_DATE);
        String suffix = UUID.nameUUIDFromBytes((booking.getId() + ":" + booking.getBookingCode())
                .getBytes(StandardCharsets.UTF_8)).toString().replace("-", "").substring(0, 12);
        String appTransId = date + "_" + booking.getId() + "_" + suffix;
        if (appTransId.length() > 40) {
            throw new IllegalArgumentException("Mã đặt vé quá dài để tạo giao dịch ZaloPay");
        }
        return appTransId;
    }

    private String buildRedirectUrl(Long bookingId) {
        String redirectUrl = config.getRedirectUrl();
        String separator = redirectUrl.contains("?") ? "&" : "?";
        return redirectUrl + separator + "bookingId=" + bookingId;
    }

    private boolean isSecureGatewayUrl(String value) {
        try {
            URI uri = URI.create(value);
            return "https".equalsIgnoreCase(uri.getScheme()) && uri.getHost() != null;
        } catch (IllegalArgumentException ex) {
            return false;
        }
    }

    private CreateOrderResponse parseCreateOrderResponse(String responseBody) {
        if (responseBody == null || responseBody.isBlank()) {
            return null;
        }
        try {
            return objectMapper.readValue(responseBody, CreateOrderResponse.class);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("ZaloPay trả về response tạo đơn không hợp lệ", ex);
        }
    }

    private String preferredPaymentMethods(String embedData) {
        try {
            JsonNode methods = objectMapper.readTree(embedData).get("preferred_payment_method");
            return methods == null ? "<missing>" : methods.toString();
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Không thể đọc cấu hình phương thức thanh toán ZaloPay", ex);
        }
    }

    private String sanitizeCreateOrderResponse(String responseBody) {
        if (responseBody == null) {
            return "<empty response body>";
        }
        try {
            JsonNode response = objectMapper.readTree(responseBody);
            if (!response.isObject()) {
                return "<non-object response; body redacted; length=" + responseBody.length() + ">";
            }

            ObjectNode sanitized = (ObjectNode) sanitizeResponseNode(response, null);
            for (String field : List.of(
                    "return_code", "return_message", "sub_return_code", "sub_return_message",
                    "order_url", "qr_code", "zp_trans_token", "order_token")) {
                if (!sanitized.has(field)) {
                    sanitized.put(field, "<missing>");
                }
            }
            sanitized.put("order_url_matches_qr_code",
                    response.hasNonNull("order_url") && response.hasNonNull("qr_code")
                            && response.path("order_url").asText().equals(response.path("qr_code").asText()));
            return objectMapper.writeValueAsString(sanitized);
        } catch (JsonProcessingException ex) {
            return "<unparseable response; body redacted; length=" + responseBody.length() + ">";
        }
    }

    private JsonNode sanitizeResponseNode(JsonNode value, String fieldName) {
        if (fieldName != null) {
            String normalizedName = fieldName.toLowerCase(Locale.ROOT);
            if (normalizedName.equals("order_url")) {
                return objectMapper.getNodeFactory().textNode(
                        value.isNull() ? "<null>" : describeGatewayUrl(value.asText()));
            }
            if (normalizedName.equals("qr_code")) {
                return objectMapper.getNodeFactory().textNode(describeRedactedValue(value));
            }
            if (normalizedName.contains("token") || normalizedName.contains("secret")
                    || normalizedName.equals("mac") || normalizedName.endsWith("_key")) {
                return objectMapper.getNodeFactory().textNode("<REDACTED>");
            }
        }
        if (value.isObject()) {
            ObjectNode sanitized = objectMapper.createObjectNode();
            value.fields().forEachRemaining(entry ->
                    sanitized.set(entry.getKey(), sanitizeResponseNode(entry.getValue(), entry.getKey())));
            return sanitized;
        }
        if (value.isArray()) {
            var sanitized = objectMapper.createArrayNode();
            value.forEach(item -> sanitized.add(sanitizeResponseNode(item, null)));
            return sanitized;
        }
        return value.deepCopy();
    }

    private String describeGatewayUrl(String value) {
        try {
            URI uri = URI.create(value);
            if (uri.getScheme() == null || uri.getHost() == null) {
                return "<not-an-absolute-url; value redacted; length=" + value.length() + ">";
            }
            String host = uri.getHost();
            if (uri.getPort() >= 0) {
                host += ":" + uri.getPort();
            }
            return uri.getScheme() + "://" + host + "/<path-and-query-redacted>";
        } catch (IllegalArgumentException ex) {
            return "<invalid-url; value redacted; length=" + value.length() + ">";
        }
    }

    private String describeRedactedValue(JsonNode value) {
        if (value == null || value.isNull()) {
            return "<missing>";
        }
        String text = value.asText();
        return "<REDACTED; length=" + text.length() + ">";
    }

    private String toJson(Object value) {
        try {
            return objectMapper.writeValueAsString(value);
        } catch (JsonProcessingException ex) {
            throw new IllegalStateException("Không thể tạo dữ liệu đơn hàng ZaloPay", ex);
        }
    }

    private void ensureConfigured() {
        if (config.getAppId().isBlank() || config.getKey1().isBlank() || config.getKey2().isBlank()
                || config.getCallbackUrl().isBlank()) {
            throw new IllegalStateException(
                    "Hãy cấu hình ZALOPAY_APP_ID, ZALOPAY_KEY1, ZALOPAY_KEY2 và ZALOPAY_CALLBACK_URL trong backend/.env");
        }
        parseAppId();
    }

    private int parseAppId() {
        try {
            return Integer.parseInt(config.getAppId());
        } catch (NumberFormatException ex) {
            throw new IllegalStateException("ZALOPAY_APP_ID phải là số nguyên theo API ZaloPay V2", ex);
        }
    }

    private boolean hasValidMac(String key, String data, String receivedMac) {
        if (key == null || key.isBlank() || data == null || receivedMac == null) {
            return false;
        }
        byte[] expected = hmacSha256(key, data).getBytes(StandardCharsets.US_ASCII);
        byte[] actual = receivedMac.toLowerCase(Locale.ROOT).getBytes(StandardCharsets.US_ASCII);
        return MessageDigest.isEqual(expected, actual);
    }

    private String hmacSha256(String key, String data) {
        try {
            Mac mac = Mac.getInstance("HmacSHA256");
            mac.init(new SecretKeySpec(key.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
            return HexFormat.of().formatHex(mac.doFinal(data.getBytes(StandardCharsets.UTF_8)));
        } catch (NoSuchAlgorithmException | InvalidKeyException ex) {
            throw new IllegalStateException("Không thể tạo chữ ký HMAC-SHA256 cho ZaloPay", ex);
        }
    }

    public record PaymentLink(String paymentUrl, String appTransId) {}

    public record QueryOrderResult(
            int returnCode,
            String returnMessage,
            Boolean isProcessing,
            Long amount,
            Long zpTransId,
            Long serverTime) {}

    private record Item(String itemid, String itemname, long itemprice, int itemquantity) {}

    private record CreateOrderResponse(
            @JsonProperty("return_code") int returnCode,
            @JsonProperty("return_message") String returnMessage,
            @JsonProperty("sub_return_code") Integer subReturnCode,
            @JsonProperty("sub_return_message") String subReturnMessage,
            @JsonProperty("order_url") String orderUrl,
            @JsonProperty("qr_code") String qrCode,
            @JsonProperty("zp_trans_token") String zpTransToken,
            @JsonProperty("order_token") String orderToken) {}

    private record CreateOrderRequest(
            @JsonProperty("app_id") int appId,
            @JsonProperty("app_user") String appUser,
            @JsonProperty("app_trans_id") String appTransId,
            @JsonProperty("app_time") long appTime,
            @JsonProperty("expire_duration_seconds") long expireDurationSeconds,
            @JsonProperty("amount") long amount,
            @JsonProperty("description") String description,
            @JsonInclude(JsonInclude.Include.NON_EMPTY)
            @JsonProperty("callback_url") String callbackUrl,
            @JsonProperty("item") String item,
            @JsonProperty("embed_data") String embedData,
            @JsonProperty("mac") String mac,
            @JsonProperty("bank_code") String bankCode) {}

    private record QueryOrderRequest(
            @JsonProperty("app_id") int appId,
            @JsonProperty("app_trans_id") String appTransId,
            @JsonProperty("mac") String mac) {}

    private record QueryOrderResponse(
            @JsonProperty("return_code") int returnCode,
            @JsonProperty("return_message") String returnMessage,
            @JsonProperty("is_processing") Boolean isProcessing,
            @JsonProperty("amount") Long amount,
            @JsonProperty("zp_trans_id") Long zpTransId,
            @JsonProperty("server_time") Long serverTime) {}
}
