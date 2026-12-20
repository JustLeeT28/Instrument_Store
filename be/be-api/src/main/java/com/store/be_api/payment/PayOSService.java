package com.store.be_api.payment;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.store.be_api.order.Order;
import com.store.be_api.order.OrderItem;
import com.store.be_api.user.User;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.HexFormat;
import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

@Service
public class PayOSService {
    private static final String PAYMENT_REQUEST_PATH = "/v2/payment-requests";

    private final PayOSProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(java.time.Duration.ofSeconds(5)).build();

    public PayOSService(PayOSProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
    }

    public record PaymentLinkResult(String checkoutUrl, Long payosOrderCode) {}

    public PaymentLinkResult createPaymentLink(Order order, User user, List<OrderItem> items, long expiresAt) {
        validateConfiguration();

        try {
            long amount = toAmount(order.getTotal());
            long payosOrderCode = Objects.requireNonNull(order.getPayosOrderCode(), "payosOrderCode");
            String description = buildDescription(payosOrderCode);
            String returnUrl = properties.getFrontendBaseUrl() + "/orders?payment=success&orderCode=" + payosOrderCode;
            String cancelUrl = properties.getFrontendBaseUrl() + "/orders?payment=cancelled&orderCode=" + payosOrderCode;

            Map<String, Object> requestBody = new LinkedHashMap<>();
            requestBody.put("orderCode", payosOrderCode);
            requestBody.put("amount", amount);
            requestBody.put("expiredAt", expiresAt);
            requestBody.put("description", description);
            requestBody.put("buyerName", user.getFullName());
            requestBody.put("buyerEmail", user.getEmail());
            requestBody.put("cancelUrl", cancelUrl);
            requestBody.put("returnUrl", returnUrl);
            requestBody.put("items", buildItems(items));
            requestBody.put("signature", buildSignature(amount, cancelUrl, description, payosOrderCode, returnUrl));

            HttpRequest request = HttpRequest.newBuilder()
                    .uri(URI.create(properties.getBaseUrl() + PAYMENT_REQUEST_PATH))
                    .timeout(java.time.Duration.ofSeconds(12))
                    .header("Content-Type", "application/json")
                    .header("x-client-id", properties.getClientId())
                    .header("x-api-key", properties.getApiKey())
                    .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(requestBody)))
                    .build();

            HttpResponse<String> response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                throw new ResponseStatusException(
                        response.statusCode() >= 400 && response.statusCode() < 500 && response.statusCode() != 408
                                ? HttpStatus.UNPROCESSABLE_ENTITY : HttpStatus.BAD_GATEWAY,
                        "PayOS khong the tao link thanh toan: " + extractPayOSMessage(response.body()));
            }

            JsonNode root = objectMapper.readTree(response.body());
            String code = root.path("code").asText("");
            if (!"00".equals(code)) {
                String desc = root.path("desc").asText("PayOS returned an error");
                throw new ResponseStatusException(code.isBlank() ? HttpStatus.BAD_GATEWAY : HttpStatus.UNPROCESSABLE_ENTITY,
                        "PayOS: " + desc);
            }

            String checkoutUrl = root.path("data").path("checkoutUrl").asText(null);
            if (checkoutUrl == null || checkoutUrl.isBlank()) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "PayOS khong tra ve checkoutUrl");
            }

            return new PaymentLinkResult(checkoutUrl, payosOrderCode);
        } catch (ResponseStatusException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Khong the ket noi PayOS", ex);
        }
    }

    public record PaymentDetails(long orderCode, long amount, long amountPaid, long amountRemaining, String status) {}

    public PaymentDetails getPayment(long orderCode) {
        return requestDetails(orderCode, null);
    }

    public PaymentDetails cancelExpiredLink(long orderCode) {
        return requestDetails(orderCode, "Reservation expired");
    }

    public PaymentDetails cancelByCustomer(long orderCode) {
        return requestDetails(orderCode, "Customer requested cancellation");
    }

    private PaymentDetails requestDetails(long orderCode, String reason) {
        boolean cancel = reason != null;
        validateConfiguration();
        try {
            var builder = HttpRequest.newBuilder()
                    .uri(URI.create(properties.getBaseUrl() + PAYMENT_REQUEST_PATH + "/" + orderCode + (cancel ? "/cancel" : "")))
                    .timeout(java.time.Duration.ofSeconds(10))
                    .header("x-client-id", properties.getClientId())
                    .header("x-api-key", properties.getApiKey());
            HttpRequest request = cancel
                    ? builder.header("Content-Type", "application/json")
                        .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(Map.of("cancellationReason", reason)))).build()
                    : builder.GET().build();
            var response = httpClient.send(request, HttpResponse.BodyHandlers.ofString());
            if (response.statusCode() != 200) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "PayOS không thể xác minh giao dịch");
            }
            JsonNode root = objectMapper.readTree(response.body());
            JsonNode data = root.path("data");
            if (!"00".equals(root.path("code").asText()) || !data.path("status").isTextual()) {
                throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Phản hồi PayOS không hợp lệ");
            }
            return new PaymentDetails(requiredNumber(data, "orderCode"), requiredNumber(data, "amount"),
                    requiredNumber(data, "amountPaid"), requiredNumber(data, "amountRemaining"),
                    data.path("status").textValue());
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Xác minh bị gián đoạn", ex);
        } catch (java.io.IOException ex) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Không thể kết nối PayOS", ex);
        }
    }

    private long requiredNumber(JsonNode data, String key) {
        JsonNode value = data.path(key);
        if (!value.isIntegralNumber() || !value.canConvertToLong()) {
            throw new ResponseStatusException(HttpStatus.BAD_GATEWAY, "Dữ liệu PayOS không hợp lệ");
        }
        return value.longValue();
    }

    private void validateConfiguration() {
        if (isMissingPayOSValue(properties.getClientId())
                || isMissingPayOSValue(properties.getApiKey())
                || isMissingPayOSValue(properties.getChecksumKey())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "PayOS chua duoc cau hinh");
        }
    }

    private boolean isMissingPayOSValue(String value) {
        if (isBlank(value)) {
            return true;
        }

        String normalized = value.trim().toLowerCase();
        return normalized.startsWith("your_")
                || normalized.contains("placeholder")
                || normalized.contains("change_me");
    }

    private List<Map<String, Object>> buildItems(List<OrderItem> items) {
        List<Map<String, Object>> result = new ArrayList<>();
        if (items == null) {
            return result;
        }

        for (OrderItem item : items) {
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("name", item.getProductName());
            row.put("quantity", item.getQuantity());
            row.put("price", toAmount(item.getUnitPrice()));
            row.put("unit", "cai");
            result.add(row);
        }
        return result;
    }

    private String buildSignature(long amount, String cancelUrl, String description, long orderCode, String returnUrl)
            throws Exception {
        String payload = "amount=" + amount
                + "&cancelUrl=" + cancelUrl
                + "&description=" + description
                + "&orderCode=" + orderCode
                + "&returnUrl=" + returnUrl;
        return hmacSha256(payload, properties.getChecksumKey());
    }

    private String hmacSha256(String payload, String secret) throws Exception {
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        byte[] bytes = mac.doFinal(payload.getBytes(StandardCharsets.UTF_8));
        return HexFormat.of().formatHex(bytes);
    }

    static long toAmount(java.math.BigDecimal value) {
        if (value == null) {
            return 0L;
        }
        return value.setScale(0, java.math.RoundingMode.HALF_UP).longValueExact();
    }

    private String buildDescription(long payosOrderCode) {
        String digits = Long.toString(Math.abs(payosOrderCode));
        String suffix = digits.length() > 7 ? digits.substring(digits.length() - 7) : digits;
        return "DH" + suffix;
    }

    private boolean isBlank(String value) {
        return value == null || value.trim().isEmpty();
    }

    private String extractPayOSMessage(String body) {
        if (body == null || body.isBlank()) {
            return "khong co noi dung phan hoi";
        }

        try {
            JsonNode root = objectMapper.readTree(body);
            String code = root.path("code").asText("");
            String desc = root.path("desc").asText("");
            if (!code.isBlank() || !desc.isBlank()) {
                return (!code.isBlank() ? code + ": " : "") + desc;
            }
        } catch (Exception ignored) {
            // fall back to raw body below
        }

        return body.length() > 240 ? body.substring(0, 240) + "..." : body;
    }
}
