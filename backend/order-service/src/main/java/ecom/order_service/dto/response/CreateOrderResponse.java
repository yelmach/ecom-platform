package ecom.order_service.dto.response;

import java.math.BigDecimal;
import java.util.List;

import ecom.order_service.model.Order;

public record CreateOrderResponse(List<Item> items, BigDecimal totalAmount, String deliveryAddress,
        String paymentMethod) {

    public record Item(String productId, String productName, int quantity, BigDecimal unitPrice,
            BigDecimal quantityTotalPrice) {
    }

    public static CreateOrderResponse fromOrders(List<Order> orders) {
        List<CreateOrderResponse.Item> items = orders.stream()
                .flatMap(order -> order.getItems().stream())
                .map(item -> new Item(item.getProductId(), item.getProductName(), item.getQuantity(),
                        item.getUnitPrice(), item.getUnitPrice().multiply(BigDecimal.valueOf(item.getQuantity()))))
                .toList();
        BigDecimal total = orders.stream().map(Order::getTotalAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new CreateOrderResponse(items, total, orders.getFirst().getDeliveryAddress(), "PAY_ON_DELIVERY");
    }
}
