package ecom.order_service.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import ecom.order_service.dto.request.AddCartItemRequest;
import ecom.order_service.dto.response.CartResponse;
import ecom.order_service.dto.response.CartResponse.Availability;
import ecom.order_service.dto.response.CartResponse.Item;
import ecom.order_service.exception.CartException;
import ecom.order_service.helpers.CartHelper;
import ecom.order_service.model.Cart;
import ecom.order_service.model.CartItem;
import ecom.order_service.repository.CartRepository;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class CartService {

    private static final BigDecimal ZERO_MAD = BigDecimal.ZERO.setScale(2);

    private final CartRepository cartRepository;
    private final CartHelper cartHelper;

    public CartResponse getCart(String buyerId) {
        Cart cart = cartRepository.find(buyerId);
        List<CartItem> items = cart == null ? List.of() : cart.getItems();
        List<Item> cartItems = cartHelper.buildCartLines(items);
        BigDecimal total = cartItems.stream()
                .filter(item -> item.availability() == Availability.AVAILABLE)
                .map(Item::quantityTotalPrice)
                .reduce(ZERO_MAD, BigDecimal::add);
        return new CartResponse(cartItems, total);
    }

    public void addToCart(String buyerId, AddCartItemRequest request) {
        String productId = request.productId();
        int quantity = request.quantity().intValueExact();

        int available = cartHelper.checkProductIfExist(productId).availableQuantity();
        cartHelper.checkStock(quantity, available);

        switch (cartRepository.addItem(buyerId, new CartItem(productId, quantity), available, Instant.now())) {
            case ADDED -> {
                // the item was added succefully
            }
            case INSUFFICIENT_STOCK -> throw cartHelper.insufficientStock(available);
            case CONCURRENT_CHANGE -> throw new CartException(HttpStatus.CONFLICT,
                    "Your cart changed while saving. Refresh it and try again.");
        }
    }

    public void updateItemQuantity(String buyerId, String productId, int quantity) {
        if (!cartRepository.containsItem(buyerId, productId)) {
            throw itemNotFound();
        }
        int available = cartHelper.checkProductIfExist(productId).availableQuantity();
        cartHelper.checkStock(quantity, available);
        if (!cartRepository.setItemQuantity(buyerId, productId, quantity, Instant.now())) {
            throw itemNotFound();
        }
    }

    public void remove(String buyerId, String productId) {
        cartRepository.removeItem(buyerId, productId, Instant.now());
    }

    public void clearCart(String buyerId) {
        cartRepository.clearCart(buyerId, Instant.now());
    }

    private CartException itemNotFound() {
        return new CartException(HttpStatus.NOT_FOUND, "This item is no longer in your cart.");
    }
}
