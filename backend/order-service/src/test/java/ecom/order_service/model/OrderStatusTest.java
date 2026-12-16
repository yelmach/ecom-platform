package ecom.order_service.model;

import static ecom.order_service.model.OrderStatus.CANCELLED;
import static ecom.order_service.model.OrderStatus.CONFIRMED;
import static ecom.order_service.model.OrderStatus.DELIVERED;
import static ecom.order_service.model.OrderStatus.PENDING;
import static ecom.order_service.model.OrderStatus.SHIPPED;
import static ecom.order_service.model.OrderStatus.Actor.BUYER;
import static ecom.order_service.model.OrderStatus.Actor.SELLER;
import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;

class OrderStatusTest {
    @Test
    void definesTheBuyerAndSellerTransitions() {
        assertThat(PENDING.allowedTransitions(BUYER)).containsExactly(CANCELLED);
        assertThat(PENDING.allowedTransitions(SELLER)).containsExactlyInAnyOrder(CONFIRMED, CANCELLED);
        assertThat(CONFIRMED.allowedTransitions(BUYER)).isEmpty();
        assertThat(CONFIRMED.allowedTransitions(SELLER)).containsExactlyInAnyOrder(SHIPPED, CANCELLED);
        assertThat(SHIPPED.allowedTransitions(BUYER)).isEmpty();
        assertThat(SHIPPED.allowedTransitions(SELLER)).containsExactly(DELIVERED);
        for (var actor : OrderStatus.Actor.values()) {
            assertThat(DELIVERED.allowedTransitions(actor)).isEmpty();
            assertThat(CANCELLED.allowedTransitions(actor)).isEmpty();
        }
    }
}
