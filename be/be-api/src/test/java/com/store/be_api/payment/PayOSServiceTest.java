package com.store.be_api.payment;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.sun.net.httpserver.HttpServer;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.web.server.ResponseStatusException;
import static org.assertj.core.api.Assertions.*;

class PayOSServiceTest {
    private HttpServer server;
    private PayOSService gateway;

    @BeforeEach
    void start() throws Exception {
        server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        var properties = new PayOSProperties();
        properties.setBaseUrl("http://127.0.0.1:" + server.getAddress().getPort());
        properties.setClientId("test-client");
        properties.setApiKey("test-api");
        properties.setChecksumKey("test-key");
        properties.setFrontendBaseUrl("http://localhost:5173");
        gateway = new PayOSService(properties, new ObjectMapper());
    }

    private void respond(String body) {
        server.createContext("/v2/payment-requests/123", exchange -> {
            try (exchange) {
                var headers = exchange.getRequestHeaders();
                if (!"GET".equals(exchange.getRequestMethod())
                        || !"test-client".equals(headers.getFirst("x-client-id"))
                        || !"test-api".equals(headers.getFirst("x-api-key"))) {
                    exchange.sendResponseHeaders(403, -1);
                    return;
                }
                byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
    }

    @AfterEach
    void stop() {
        server.stop(0);
    }

    @Test
    void sendsExpiryInSecondsAndCancelsOnlyTheRequestedLink() {
        var mapper = new ObjectMapper();
        server.createContext("/v2/payment-requests", exchange -> {
            try (exchange) {
                var request = mapper.readTree(exchange.getRequestBody());
                boolean cancel = exchange.getRequestURI().getPath().equals("/v2/payment-requests/123/cancel");
                boolean valid = cancel ? request.hasNonNull("cancellationReason")
                        : request.path("expiredAt").asLong() == 1900000000L && request.path("orderCode").asLong() == 123;
                if (!valid || !"POST".equals(exchange.getRequestMethod())) {
                    exchange.sendResponseHeaders(400, -1);
                    return;
                }
                String response = cancel
                        ? """
                          {"code":"00","data":{"orderCode":123,"amount":5000,"amountPaid":0,"amountRemaining":5000,"status":"CANCELLED"}}
                          """
                        : """
                          {"code":"00","data":{"checkoutUrl":"https://example.invalid/pay"}}
                          """;
                byte[] bytes = response.getBytes(StandardCharsets.UTF_8);
                exchange.sendResponseHeaders(200, bytes.length);
                exchange.getResponseBody().write(bytes);
            }
        });
        server.start();
        var order = com.store.be_api.order.Order.builder().payosOrderCode(123L)
                .total(java.math.BigDecimal.valueOf(5000)).build();
        var user = com.store.be_api.user.User.builder().email("test@local.invalid").build();
        assertThat(gateway.createPaymentLink(order, user, java.util.List.of(), 1900000000L).checkoutUrl())
                .isEqualTo("https://example.invalid/pay");
        assertThat(gateway.cancelExpiredLink(123).status()).isEqualTo("CANCELLED");
    }

    @Test
    void readsProviderPaymentDetails() {
        respond("""
                {"code":"00","data":{"orderCode":123,"amount":5000,"amountPaid":5000,
                "amountRemaining":0,"status":"PAID"}}
                """);
        assertThat(gateway.getPayment(123)).isEqualTo(new PayOSService.PaymentDetails(123, 5000, 5000, 0, "PAID"));
    }

    @Test
    void missingBalanceIsNotInterpretedAsZero() {
        respond("""
                {"code":"00","data":{"orderCode":123,"amount":5000,"amountPaid":5000,"status":"PAID"}}
                """);
        assertThatThrownBy(() -> gateway.getPayment(123)).isInstanceOf(ResponseStatusException.class);
    }
}
