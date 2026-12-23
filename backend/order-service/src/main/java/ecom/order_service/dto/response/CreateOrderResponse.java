package ecom.order_service.dto.response;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;

import com.fasterxml.jackson.annotation.JsonInclude;

import ecom.order_service.model.Order;
import ecom.order_service.model.OrderItem;
import ecom.order_service.model.OrderStatus;
import ecom.order_service.model.OrderStatusEvent;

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
            List<Item> items, BigDecimal totalAmount, boolean cancelling,
            @JsonInclude(JsonInclude.Include.NON_NULL) String deliveryAddress,
            @JsonInclude(JsonInclude.Include.NON_NULL) List<OrderStatusEvent> timeline) {
        public static SellerOrder sellerOrder(Order order) {
            return fromOrder(order, false);
        }

        public static SellerOrder withDetails(Order order) {
            return fromOrder(order, true);
        }

        private static SellerOrder fromOrder(Order order, boolean includeDetails) {
            List<Item> items = order.getItems().stream().map(Item::fromOrderItem).toList();
            String sellerId = order.getItems().getFirst().getSellerId();
            return new SellerOrder(order.getId().toHexString(), sellerId,
                    order.getStatus(), order.getCreatedAt(), items, order.getTotalAmount(),
                    order.getCancellationRequestedBy() != null,
                    includeDetails ? order.getDeliveryAddress() : null,
                    includeDetails ? buildTimeline(order) : null);
        }

        private static List<OrderStatusEvent> buildTimeline(Order order) {
            List<OrderStatusEvent> timeline = new ArrayList<>();
            if (order.getStatusHistory() != null) {
                timeline.addAll(order.getStatusHistory());
            }

            timeline.sort(Comparator.comparing(OrderStatusEvent::changedAt));
            return List.copyOf(timeline);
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
