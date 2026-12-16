package ecom.order_service.model;

import java.util.Set;

public enum OrderStatus {
    PENDING, CONFIRMED, SHIPPED, DELIVERED, CANCELLED;

    public enum Actor { BUYER, SELLER }

    public Set<OrderStatus> allowedTransitions(Actor actor) {
        return switch (this) {
            case PENDING -> actor == Actor.SELLER ? Set.of(CONFIRMED, CANCELLED) : Set.of(CANCELLED);
            case CONFIRMED -> actor == Actor.SELLER ? Set.of(SHIPPED, CANCELLED) : Set.of();
            case SHIPPED -> actor == Actor.SELLER ? Set.of(DELIVERED) : Set.of();
            case DELIVERED, CANCELLED -> Set.of();
        };
    }
}
