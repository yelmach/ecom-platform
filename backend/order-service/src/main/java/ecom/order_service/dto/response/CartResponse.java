package ecom.order_service.dto.response;

import java.math.BigDecimal;
import java.util.List;

public record CartResponse(List<Item> items, BigDecimal total, String currency) {

    public record Item(String productId, String productName, List<String> mediaIds, int quantity, int availableQuantity,
                BigDecimal unitPrice, BigDecimal quantityTotalPrice, Availability availability) {
    }

    public enum Availability {
        AVAILABLE, DELETED, OUT_OF_STOCK, INSUFFICIENT_STOCK
    }
}
