package ecom.order_service.dto.checkout;

import ecom.order_service.model.CartItem;
import ecom.order_service.model.OrderItem;

public record CheckoutLine(CartItem cartItem, OrderItem orderItem) {
}
