package ecom.order_service.cart.services;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import ecom.order_service.cart.client.CartProductClient;
import ecom.order_service.cart.client.CartProductClient.Product;
import ecom.order_service.cart.dto.response.CartResponse;
import ecom.order_service.cart.dto.response.CartResponse.Availability;
import ecom.order_service.cart.dto.response.CartResponse.CartItemResponse;
import ecom.order_service.cart.exceptions.CartException;
import ecom.order_service.cart.models.Cart;
import ecom.order_service.cart.models.CartItem;
import ecom.order_service.cart.repository.CartRepository;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class CartService {
    private static final BigDecimal ZERO_USD = BigDecimal.ZERO.setScale(2);
    private static final int WRITE_ATTEMPTS = 5;

    private final CartRepository cartRepository;
    private final CartProductClient products;

    public CartResponse read(String buyerId) {
        List<CartItem> items = itemsOf(cartRepository.find(buyerId));
        return buildCartResponse(items, products.find(items.stream().map(CartItem::productId).toList()));
    }

    public CartResponse changeQuantity(String buyerId, String productId, int quantity, boolean increment) {
        for (int attempt = 0; attempt < WRITE_ATTEMPTS; attempt++) {
            Cart previous = cartRepository.find(buyerId);
            Map<String, CartItem> items = new LinkedHashMap<>();
            for (CartItem item : itemsOf(previous)) {
                items.put(item.productId(), item);
            }
            CartItem current = items.get(productId);
            if (!increment && current == null) {
                throw new CartException(HttpStatus.NOT_FOUND, "Product is not in your cart");
            }

            long requestedQuantity = increment && current != null ? (long) current.quantity() + quantity : quantity;
            List<String> productIds = new ArrayList<>(items.keySet());
            if (current == null) {
                productIds.add(productId);
            }
            Map<String, Product> catalog = products.find(productIds);
            checkStock(productId, catalog.get(productId), requestedQuantity);

            items.put(productId, new CartItem(productId, (int) requestedQuantity));
            List<CartItem> updatedItems = List.copyOf(items.values());
            CartResponse result = buildCartResponse(updatedItems, catalog);
            if (cartRepository.write(buyerId, previous, updatedItems)) {
                return result;
            }
        }
        throw new CartException(HttpStatus.CONFLICT, "Your cart changed. Please try again");
    }

    public void remove(String buyerId, String productId) {
        cartRepository.remove(buyerId, productId);
    }

    public void clear(String buyerId) {
        cartRepository.clear(buyerId);
    }

    private CartResponse buildCartResponse(List<CartItem> items, Map<String, Product> catalog) {
        List<CartItemResponse> cartItemResponses = items.stream().map(item -> buildCartItemResponse(item, catalog.get(item.productId()))).toList();
        BigDecimal total = cartItemResponses.stream().filter(cartItemResponse -> cartItemResponse.availability() == Availability.AVAILABLE)
                .map(CartItemResponse::subtotal).reduce(ZERO_USD, BigDecimal::add);
        return new CartResponse(cartItemResponses, total);
    }

    private CartItemResponse buildCartItemResponse(CartItem item, Product product) {
        if (product == null) {
            return new CartItemResponse(item.productId(), "Deleted product", item.quantity(), null, null, 0,
                    Availability.DELETED, List.of());
        }
        int available = product.availableQuantity();
        Availability status = Availability.AVAILABLE;
        if (available == 0) {
            status = Availability.OUT_OF_STOCK;
        } else if (item.quantity() > available) {
            status = Availability.INSUFFICIENT_STOCK;
        }
        BigDecimal unitPrice = product.price().setScale(2, RoundingMode.HALF_UP);
        return new CartItemResponse(item.productId(), product.name(), item.quantity(), unitPrice,
                unitPrice.multiply(BigDecimal.valueOf(item.quantity())), available, status, product.mediaIds());
    }

    private List<CartItem> itemsOf(Cart cart) {
        return cart == null ? List.of() : cart.items();
    }

    private void checkStock(String productId, Product product, long requestedQuantity) {
        if (product == null) {
            throw new CartException(HttpStatus.NOT_FOUND, "Product is no longer available");
        }
        int available = product.availableQuantity();
        if (requestedQuantity > available) {
            throw new CartException(HttpStatus.CONFLICT, "Only " + available + " available in stock",
                    Map.of("productId", productId, "availableQuantity", available));
        }
    }
}
