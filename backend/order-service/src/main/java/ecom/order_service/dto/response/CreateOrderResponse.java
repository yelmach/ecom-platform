package ecom.order_service.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import ecom.order_service.model.Order;
import ecom.order_service.model.OrderItem;
import ecom.order_service.model.OrderStatus;

public record CreateOrderResponse(List<Item> items, BigDecimal totalAmount, String deliveryAddress,
        List<SellerOrder> orders, boolean cartCleanupFailed) {

    public record Item(String productId, String productName, int quantity, BigDecimal unitPrice,
            BigDecimal quantityTotalPrice) {
        static Item fromOrderItem(OrderItem item) {
            return new Item(item.getProductId(), item.getProductName(), item.getQuantity(),
                    item.getUnitPrice(),
                    item.getUnitPrice().multiply(BigDecimal.valueOf(item.getQuantity())));
        }
    }

    public record SellerOrder(String orderId, String sellerId, OrderStatus status, Instant createdAt,
            List<Item> items,
            BigDecimal totalAmount, boolean cancelling) {
        public static SellerOrder sellerOrder(Order order) {
            List<Item> items = order.getItems().stream()
                    .map(Item::fromOrderItem)
                    .toList();
            return new SellerOrder(order.getId().toHexString(), order.getItems().getFirst().getSellerId(),
                    order.getStatus(), order.getCreatedAt(), items, order.getTotalAmount(),
                    order.getCancellationRequestedBy() != null);
        }
    }

    public static CreateOrderResponse fromOrders(List<Order> orders) {
        return fromOrders(orders, false);
    }

    public static CreateOrderResponse fromOrders(List<Order> orders, boolean cartCleanupFailed) {
        List<SellerOrder> sellerOrders = orders.stream().map(SellerOrder::sellerOrder).toList();
        List<Item> items = sellerOrders.stream().flatMap(order -> order.items().stream()).toList();
        BigDecimal total = orders.stream().map(Order::getTotalAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new CreateOrderResponse(items, total, orders.getFirst().getDeliveryAddress(),
                sellerOrders, cartCleanupFailed);
    }
}
