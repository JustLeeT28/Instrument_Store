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
