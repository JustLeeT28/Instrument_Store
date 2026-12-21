package com.store.be_api.order;

import java.util.List;
import java.util.UUID;

import org.springframework.http.ResponseEntity;
import org.springframework.security.core.Authentication;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.RestController;

import com.store.be_api.order.dto.AdminOrderListResponse;
import com.store.be_api.order.dto.AdminOrderResponse;
import com.store.be_api.order.dto.AdminUpdateOrderStatusRequest;
import com.store.be_api.order.dto.CheckoutRequest;
import com.store.be_api.order.dto.CheckoutResponse;
import com.store.be_api.order.dto.OrderListResponse;
import com.store.be_api.order.dto.OrderResponse;
import com.store.be_api.payment.PayOSCheckoutService;

import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/orders")
@RequiredArgsConstructor
public class OrderController {

    private final OrderService orderService;
    private final PayOSCheckoutService payOSCheckoutService;

    @PostMapping("/checkout/preview")
    public PayOSCheckoutService.Quote preview(Authentication authentication, @RequestBody CheckoutRequest request) {
        return payOSCheckoutService.preview(authentication, selectedProducts(request), request.getCouponCode());
    }

    @PostMapping("/checkout")
    public ResponseEntity<CheckoutResponse> checkout(Authentication authentication,
            @jakarta.validation.Valid @RequestBody CheckoutRequest request) {
        return ResponseEntity.ok(payOSCheckoutService.createCheckout(authentication, selectedProducts(request), request));
    }

    private List<UUID> selectedProducts(CheckoutRequest request) {
        List<UUID> productIds;
        try {
            productIds = request.getProductIds() == null ? List.of()
                    : request.getProductIds().stream().map(UUID::fromString).toList();
        } catch (IllegalArgumentException | NullPointerException ex) {
            throw new org.springframework.web.server.ResponseStatusException(
                    org.springframework.http.HttpStatus.BAD_REQUEST, "Mã sản phẩm không hợp lệ");
        }
        return productIds;
    }

    @GetMapping
    public OrderListResponse getOrders(
            Authentication authentication,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size) {
        return orderService.getOrders(authentication, page, size);
    }

    @GetMapping("/{orderId}")
    public ResponseEntity<OrderResponse> getOrderById(
            Authentication authentication,
            @PathVariable UUID orderId) {
        OrderResponse order = orderService.getOrderById(authentication, orderId);
        return ResponseEntity.ok(order);
    }

    @GetMapping("/admin")
    @PreAuthorize("hasRole('ADMIN')")
    public AdminOrderListResponse getAdminOrders(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "10") int size,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String status) {
        return orderService.getAdminOrders(page, size, status == null ? null : OrderStatus.fromValue(status), q);
    }

    @PatchMapping("/admin/{orderId}/status")
    @PreAuthorize("hasRole('ADMIN')")
    public AdminOrderResponse updateAdminOrderStatus(
            Authentication authentication,
            @PathVariable UUID orderId,
            @RequestBody AdminUpdateOrderStatusRequest request) {
        return orderService.updateAdminOrderStatus(authentication, orderId, request);
    }
}
