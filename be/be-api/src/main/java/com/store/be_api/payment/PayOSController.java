package com.store.be_api.payment;

import java.util.Map;

import lombok.RequiredArgsConstructor;
import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/payments/payos")
@RequiredArgsConstructor
public class PayOSController {

    private final PayOSCheckoutService payOSCheckoutService;

    @org.springframework.web.bind.annotation.GetMapping("/pending")
    public java.util.List<PaymentSessionRepository.PendingLink> pending(Authentication auth) {
        return payOSCheckoutService.pendingLinks(auth);
    }

    @PostMapping("/{code}/cancel")
    public PayOSCheckoutService.Confirmation cancel(Authentication auth, @PathVariable long code) {
        return payOSCheckoutService.cancelLink(auth, code);
    }

    @PostMapping("/webhook")
    public ResponseEntity<Map<String, Object>> webhook(@RequestBody PayOSWebhookRequest request) {
        payOSCheckoutService.handleWebhook(request);
        return ResponseEntity.ok(Map.of("success", true));
    }

    @PostMapping("/confirm/{payosOrderCode}")
    public PayOSCheckoutService.Confirmation confirm(
            Authentication authentication,
            @PathVariable Long payosOrderCode) {
        return payOSCheckoutService.confirmSuccessfulPayment(authentication, payosOrderCode);
    }
}
