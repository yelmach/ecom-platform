package ecom.order_service.dto.response;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import ecom.order_service.dto.response.CartResponse.Item;

public record CreateOrderResponse(UUID checkoutId, Status status, String message,
        List<Item> items, BigDecimal total, List<String> orderIds, List<LineIssue> issues) {

    public enum Status {
        SAVED, PRICE_CHANGED, CART_CHANGED
    }

    public record LineIssue(String productId, String productName, String message) {
    }
}
