package ecom.order_service.dto.response;

import java.math.BigDecimal;
import java.util.List;

import ecom.order_service.model.Order;
import ecom.order_service.model.OrderStatus;

public record CreateOrderResponse(List<Item> items, BigDecimal totalAmount, String deliveryAddress,
        String paymentMethod, List<SellerOrder> orders, boolean cartCleanupFailed) {

    public record Item(String productId, String productName, int quantity, BigDecimal unitPrice,
            BigDecimal quantityTotalPrice) {
    }

    public record SellerOrder(String orderId, OrderStatus status, List<Item> items, BigDecimal totalAmount) {
    }

    public static CreateOrderResponse fromOrders(List<Order> orders) {
        return fromOrders(orders, false);
    }

    public static CreateOrderResponse fromOrders(List<Order> orders, boolean cartCleanupFailed) {
        List<SellerOrder> sellerOrders = orders.stream().map(CreateOrderResponse::sellerOrder).toList();
        List<Item> items = sellerOrders.stream().flatMap(order -> order.items().stream()).toList();
        BigDecimal total = orders.stream().map(Order::getTotalAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new CreateOrderResponse(items, total, orders.getFirst().getDeliveryAddress(), "PAY_ON_DELIVERY",
                sellerOrders, cartCleanupFailed);
    }

    private static SellerOrder sellerOrder(Order order) {
        List<Item> items = order.getItems().stream()
                .map(item -> new Item(item.getProductId(), item.getProductName(), item.getQuantity(),
                        item.getUnitPrice(), item.getUnitPrice().multiply(BigDecimal.valueOf(item.getQuantity()))))
                .toList();
        return new SellerOrder(order.getId().toHexString(), order.getStatus(), items, order.getTotalAmount());
    }
}
