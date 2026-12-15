package ecom.order_service.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import ecom.order_service.service.CartProductClient.ProductDetails;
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
        List<Item> cartItems = items.stream().map(cartHelper::describe).toList();
        BigDecimal total = cartItems.stream()
                .filter(item -> item.availability() == Availability.AVAILABLE)
                .map(Item::quantityTotalPrice)
                .reduce(ZERO_MAD, BigDecimal::add);
        return new CartResponse(cartItems, total, "MAD");
    }

    public void addToCart(String buyerId, AddCartItemRequest request) {
        String productId = request.productId();
        int quantity = request.quantity().intValueExact();

        ProductDetails product = cartHelper.checkProductIfExist(productId);
        cartHelper.edit(buyerId, items -> {
            int index = CartHelper.findItemIndex(items, productId);
            int previousQuantity = index < 0 ? 0 : items.get(index).getQuantity();
            int quantityDesired = cartHelper.checkStock(previousQuantity + quantity, product.availableQuantity());
            CartItem item = new CartItem(productId, quantityDesired);
            if (index < 0) {
                items.addFirst(item);
            } else {
                items.set(index, item);
            }
            return items;
        });
    }

    public void updateItemQuantity(String buyerId, String productId, int quantity) {
        cartHelper.edit(buyerId, items -> {
            int index = CartHelper.findItemIndex(items, productId);
            if (index < 0) {
                throw new CartException(HttpStatus.NOT_FOUND, "This item is no longer in your cart.");
            }
            ProductDetails product = cartHelper.checkProductIfExist(productId);
            items.set(index, new CartItem(productId, cartHelper.checkStock(quantity, product.availableQuantity())));
            return items;
        });
    }

    public void remove(String buyerId, String productId) {
        cartHelper.edit(buyerId, items -> {
            items.removeIf(item -> item.getProductId().equals(productId));
            return items;
        });
    }

    public void clearCart(String buyerId) {
        cartRepository.clearCart(buyerId, Instant.now());
    }
}
