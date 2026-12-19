package ecom.order_service.dto.response;

import java.math.BigDecimal;
import java.util.List;

public record ProductDetails(String id, String name, BigDecimal price, Integer quantity, List<String> mediaIds,
        String sellerId, String category) {
    public int availableQuantity() {
        return quantity == null ? 0 : Math.max(0, quantity);
    }
}
