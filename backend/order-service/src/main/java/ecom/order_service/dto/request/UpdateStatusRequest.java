package ecom.order_service.dto.request;

import ecom.order_service.model.OrderStatus;
import jakarta.validation.constraints.NotNull;

public record UpdateStatusRequest(@NotNull String orderId, @NotNull OrderStatus status) {
}
