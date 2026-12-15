package ecom.order_service.helpers;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.function.UnaryOperator;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import ecom.order_service.dto.response.ProductDetails;
import ecom.order_service.dto.response.CartResponse.Availability;
import ecom.order_service.dto.response.CartResponse.Item;
import ecom.order_service.exception.CartException;
import ecom.order_service.model.Cart;
import ecom.order_service.model.CartItem;
import ecom.order_service.repository.CartRepository;
import ecom.order_service.service.CartProductClient;
import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class CartHelper {

    private static final int MAX_ATTEMPTS = 8;

    private final CartRepository cartRepository;
    private final CartProductClient products;

    public ProductDetails checkProductIfExist(String productId) {
        return products.find(productId)
                .orElseThrow(() -> new CartException(HttpStatus.NOT_FOUND, "This product is no longer available."));
    }

    public int checkStock(int desired, int available) {
        if (desired > available) {
            throw new CartException(HttpStatus.CONFLICT, "There is only " + available + "items available in stock.",
                    Map.of("availableQuantity", available));
        }
        return desired;
    }

    public List<Item> buildCartLines(List<CartItem> items) {
        if (items.isEmpty()) {
            return List.of();
        }

        List<String> productIds = items.stream().map(CartItem::getProductId).distinct().toList();
        Map<String, ProductDetails> productsById = products.findAll(productIds);
        return items.stream()
                .map(item -> buildCartLine(item, productsById.get(item.getProductId())))
                .toList();
    }

    private Item buildCartLine(CartItem item, ProductDetails product) {
        if (product == null) {
            return new Item(item.getProductId(), null, List.of(), item.getQuantity(), 0, null, null,
                    Availability.DELETED);
        }

        int availableQuantity = product.availableQuantity();
        BigDecimal price = product.price().setScale(2, RoundingMode.HALF_UP);
        Availability availability = Availability.AVAILABLE;
        if (availableQuantity == 0) {
            availability = Availability.OUT_OF_STOCK;
        } else if (item.getQuantity() > availableQuantity) {
            availability = Availability.INSUFFICIENT_STOCK;
        }
        BigDecimal quantityTotalPrice = price.multiply(BigDecimal.valueOf(item.getQuantity()));
        return new Item(item.getProductId(), product.name(), product.mediaIds(), item.getQuantity(), availableQuantity,
                price,
                quantityTotalPrice, availability);
    }

    public static int findItemIndex(List<CartItem> items, String productId) {
        for (int index = 0; index < items.size(); index++) {
            if (items.get(index).getProductId().equals(productId)) {
                return index;
            }
        }
        return -1;
    }

    public void edit(String buyerId, UnaryOperator<List<CartItem>> change) {
        for (int attempt = 0; attempt < MAX_ATTEMPTS; attempt++) {
            Cart cart = cartRepository.find(buyerId);
            List<CartItem> before = cart == null ? List.of() : cart.getItems();
            List<CartItem> after = change.apply(new ArrayList<>(before));
            if (before.equals(after)) {
                return;
            }

            Instant now = Instant.now();
            boolean saved = cart == null
                    ? cartRepository.insert(buyerId, after, now)
                    : cartRepository.replaceItems(cart, after, now);
            if (saved) {
                return;
            }
        }
        throw new CartException(HttpStatus.CONFLICT, "Your cart changed while saving. Refresh it and try again.");
    }
}
