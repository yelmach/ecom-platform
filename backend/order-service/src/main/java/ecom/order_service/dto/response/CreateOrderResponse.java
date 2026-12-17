package ecom.order_service.dto.response;

import java.math.BigDecimal;
import java.util.List;

public record CreateOrderResponse(List<Item> items, BigDecimal totalAmount, String deliveryAddress,
        String paymentMethod) {

    public record Item(String productId, String productName, int quantity, BigDecimal unitPrice,
            BigDecimal quantityTotalPrice) {
    }
}
