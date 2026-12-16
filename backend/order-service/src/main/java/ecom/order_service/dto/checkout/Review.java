package ecom.order_service.dto.checkout;

import java.math.BigDecimal;
import java.util.List;

import ecom.order_service.dto.response.CartResponse.Item;
import ecom.order_service.dto.response.CreateOrderResponse.LineIssue;

public record Review(List<Item> quote, BigDecimal total, List<CheckoutLine> lines, List<LineIssue> issues,
        boolean quoteChanged) {
    public boolean hasChanges() {
        return !issues.isEmpty() || quoteChanged;
    }
}
