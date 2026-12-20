package ecom.order_service.model;

import java.time.Instant;

public record OrderStatusEvent(OrderStatus status, Instant changedAt, String actorId) {
}
