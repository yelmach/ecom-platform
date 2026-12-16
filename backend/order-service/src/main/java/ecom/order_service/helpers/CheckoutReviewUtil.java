package ecom.order_service.helpers;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import ecom.order_service.dto.checkout.CheckoutLine;
import ecom.order_service.dto.checkout.Review;
import ecom.order_service.dto.request.CreateOrderRequest;
import ecom.order_service.dto.request.CreateOrderRequest.ReviewedItem;
import ecom.order_service.dto.response.CartResponse.Item;
import ecom.order_service.dto.response.CreateOrderResponse.LineIssue;
import ecom.order_service.dto.response.ProductDetails;
import ecom.order_service.exception.CartException;
import ecom.order_service.model.CartItem;
import ecom.order_service.model.OrderItem;
import ecom.order_service.service.CartProductClient;
import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class CheckoutReviewUtil {

    private final CartHelper cartHelper;
    private final CartProductClient products;

    public Review review(List<CartItem> cartItems, CreateOrderRequest request) {
        Map<String, CartItem> cartByProduct = new HashMap<>();
        for (CartItem item : cartItems) {
            cartByProduct.putIfAbsent(item.getProductId(), item);
        }
        List<String> selectedIds = request.items().stream()
                .map(ReviewedItem::productId)
                .filter(cartByProduct::containsKey)
                .toList();
        Map<String, ProductDetails> catalog = selectedIds.isEmpty() ? Map.of() : products.findAll(selectedIds);

        List<Item> quote = new ArrayList<>();
        List<CheckoutLine> lines = new ArrayList<>();
        List<LineIssue> issues = new ArrayList<>();
        boolean priceChanged = false;

        for (ReviewedItem reviewed : request.items()) {
            String productId = reviewed.productId();
            CartItem cartItem = cartByProduct.get(productId);
            if (cartItem == null) {
                issues.add(new LineIssue(productId, null, "This item is no longer in your cart."));
                continue;
            }

            ProductDetails product = catalog.get(productId);
            Item current = cartHelper.buildCartLine(cartItem, product);
            String issue = lineIssue(current, reviewed);
            if (issue != null) {
                issues.add(new LineIssue(productId, current.productName(), issue));
                continue;
            }

            if (product.sellerId() == null || product.sellerId().isBlank()) {
                throw new CartException(HttpStatus.SERVICE_UNAVAILABLE,
                        "Product seller details are temporarily unavailable.");
            }
            quote.add(current);
            lines.add(new CheckoutLine(cartItem, new OrderItem(productId, product.sellerId(), product.name(),
                    product.category(), cartItem.getQuantity(), current.unitPrice())));
            priceChanged |= current.unitPrice().compareTo(reviewed.unitPrice()) != 0;
        }

        BigDecimal total = quote.stream().map(Item::quantityTotalPrice)
                .reduce(BigDecimal.ZERO.setScale(2), BigDecimal::add);
        return new Review(quote, total, lines, issues, priceChanged || total.compareTo(request.totalAmount()) != 0);
    }

    private String lineIssue(Item current, ReviewedItem reviewed) {
        return switch (current.availability()) {
            case DELETED -> "This product was removed from the catalog.";
            case OUT_OF_STOCK -> "This product is out of stock.";
            case INSUFFICIENT_STOCK -> "Only " + current.availableQuantity() + " in stock.";
            case AVAILABLE -> current.quantity() == reviewed.quantity().intValueExact()
                    ? null
                    : "The quantity in your cart changed.";
        };
    }

}
