package com.store.be_api.payment;

import com.store.be_api.cart.CartRepository;
import com.store.be_api.coupon.CouponRepository;
import com.store.be_api.product.Product;
import com.store.be_api.product.ProductRepository;
import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Propagation;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.server.ResponseStatusException;

@Service
@RequiredArgsConstructor
@Transactional(propagation = Propagation.MANDATORY)
public class InventoryReservationService {
    private final CartRepository carts;
    private final ProductRepository products;
    private final CouponRepository coupons;

    // All paths lock products by UUID, then the coupon. Never call PayOS while holding these locks.
    public List<PaymentSessionItemSnapshot> lockCartItems(UUID userId, Set<UUID> ids) {
        carts.lockCart(userId).orElseThrow(() -> conflict("Giỏ hàng trống"));
        var lines = carts.checkoutLines(userId, ids);
        if (lines.size() != ids.size()) {
            throw conflict("Giỏ hàng đã thay đổi. Vui lòng chọn lại sản phẩm.");
        }
        lines.sort(Comparator.comparing(CartRepository.CheckoutLine::getProductId));
        var snapshots = new ArrayList<PaymentSessionItemSnapshot>();
        for (var line : lines) {
            Product product = lock(line.getProductId());
            int quantity = line.getQuantity();
            if (quantity <= 0) throw conflict("Số lượng không hợp lệ");
            snapshots.add(PaymentSessionItemSnapshot.builder()
                    .productId(product.getId()).cartItemId(line.getCartItemId())
                    .productName(product.getName())
                    .variantName(product.getBrand() == null ? null : product.getBrand().getName())
                    .quantity(quantity).unitPrice(product.getBasePrice())
                    .lineTotal(product.getBasePrice().multiply(BigDecimal.valueOf(quantity))).build());
        }
        return snapshots;
    }

    public void allocate(List<PaymentSessionItemSnapshot> items, boolean cod) {
        for (var item : items) {
            // lockCartItems has loaded and locked these rows in this transaction.
            Product p = products.getReferenceById(item.getProductId());
            checkAvailable(p, item.getQuantity());
            if (cod) p.setStockQty(p.getStockQty() - item.getQuantity());
            else p.setReservedQty(p.getReservedQty() + item.getQuantity());
        }
    }

    public void settle(PaymentSession session, List<PaymentSessionItemSnapshot> items, boolean paid) {
        boolean held = session.getExpiresAt() != null;
        if (!held && !paid) return;
        if (items.isEmpty() || session.getStatus() != PaymentSessionStatus.PENDING) {
            throw conflict("Phiên giữ hàng không hợp lệ");
        }
        for (var item : items.stream().sorted(Comparator.comparing(PaymentSessionItemSnapshot::getProductId)).toList()) {
            Product p = lock(item.getProductId());
            int qty = item.getQuantity();
            if (qty <= 0) throw conflict("Số lượng không hợp lệ");
            if (held) {
                if (p.getReservedQty() < qty) throw conflict("Cần đối soát số lượng đang giữ");
                p.setReservedQty(p.getReservedQty() - qty);
            } else {
                checkAvailable(p, qty);
            }
            if (paid) p.setStockQty(p.getStockQty() - qty);
        }
        if (session.getCouponId() != null) {
            var coupon = coupons.lockById(session.getCouponId())
                    .orElseThrow(() -> conflict("Cần đối soát voucher"));
            if (held) {
                if (coupon.getReservedQty() < 1) throw conflict("Thiếu lượt voucher đang giữ");
                coupon.setReservedQty(coupon.getReservedQty() - 1);
            } else if (coupon.getQuantity() <= coupon.getReservedQty()) {
                throw conflict("Không còn lượt voucher khả dụng");
            }
            if (paid) coupon.setQuantity(coupon.getQuantity() - 1);
        }
    }

    private Product lock(UUID id) {
        return products.lockById(id).orElseThrow(() -> conflict("Sản phẩm không còn tồn tại"));
    }

    private void checkAvailable(Product p, int qty) {
        if (p.availableQty() < qty) {
            throw conflict(p.getName() + " chỉ còn " + p.availableQty() + " sản phẩm có thể đặt.");
        }
    }

    private ResponseStatusException conflict(String message) {
        return new ResponseStatusException(HttpStatus.CONFLICT, message);
    }
}
