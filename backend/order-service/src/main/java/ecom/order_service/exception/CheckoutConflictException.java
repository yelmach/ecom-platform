package ecom.order_service.exception;

import java.math.BigDecimal;
import java.util.List;

public class CheckoutConflictException extends RuntimeException {

    private final transient List<ItemIssue> items;

    public CheckoutConflictException(String message, List<ItemIssue> items) {
        super(message);
        this.items = items;
    }

    public List<ItemIssue> items() {
        return items;
    }

    public record ItemIssue(String productId, String message, BigDecimal currentUnitPrice) {

        public ItemIssue(String productId, String message) {
            this(productId, message, null);
        }
    }
}
