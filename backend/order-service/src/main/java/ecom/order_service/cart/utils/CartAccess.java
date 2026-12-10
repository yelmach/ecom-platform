package ecom.order_service.cart.utils;

import org.springframework.http.HttpStatus;

import ecom.order_service.cart.exceptions.CartException;

public class CartAccess {
    private CartAccess() {
    }

    public static String requireBuyer(String buyerId, String role) {
        if (buyerId == null || buyerId.isBlank()) {
            throw new CartException(HttpStatus.UNAUTHORIZED, "Sign in to use your cart");
        }
        if (!"CLIENT".equals(role)) {
            throw new CartException(HttpStatus.FORBIDDEN, "Only buyers can use the cart");
        }
        return buyerId;
    }
}
