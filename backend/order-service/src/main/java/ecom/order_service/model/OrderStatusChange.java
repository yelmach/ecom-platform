package ecom.order_service.model;

import java.time.Instant;

public record OrderStatusChange(OrderStatus status, Instant timestamp, String actorId) {
}
