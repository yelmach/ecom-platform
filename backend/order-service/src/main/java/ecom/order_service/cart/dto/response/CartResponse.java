package ecom.order_service.cart.dto.response;

import java.math.BigDecimal;
import java.util.List;

public record CartResponse(List<CartItemResponse> items, BigDecimal totalAmount) {
    public record CartItemResponse(String productId, String name, int quantity, BigDecimal unitPrice,
            BigDecimal subtotal,
            int availableQuantity, Availability availability, List<String> mediaIds) {
    }

    public enum Availability {
        AVAILABLE, DELETED, OUT_OF_STOCK, INSUFFICIENT_STOCK
    }
}
