package ecom.order_service.cart.controller;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import ecom.order_service.cart.dto.request.AddItemRequest;
import ecom.order_service.cart.dto.request.SetQuantityRequest;
import ecom.order_service.cart.dto.response.CartResponse;
import ecom.order_service.cart.services.CartService;
import ecom.order_service.cart.utils.CartAccess;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/cart")
@RequiredArgsConstructor
public class CartController {
    private static final String USER_ID = "X-User-Id";
    private static final String USER_ROLE = "X-User-Role";

    private final CartService cart;

    @GetMapping
    CartResponse getCart(@RequestHeader(value = USER_ID, required = false) String buyerId,
            @RequestHeader(value = USER_ROLE, required = false) String role) {
        return cart.read(CartAccess.requireBuyer(buyerId, role));
    }

    @PostMapping("/items")
    CartResponse addItem(@RequestHeader(value = USER_ID, required = false) String buyerId,
            @RequestHeader(value = USER_ROLE, required = false) String role, @Valid @RequestBody AddItemRequest request) {
        return cart.changeQuantity(CartAccess.requireBuyer(buyerId, role), request.productId(), request.quantity().intValueExact(), true);
    }

    @PatchMapping("/items/{productId}")
    CartResponse updateQuantity(@RequestHeader(value = USER_ID, required = false) String buyerId,
            @RequestHeader(value = USER_ROLE, required = false) String role, @PathVariable String productId,
            @Valid @RequestBody SetQuantityRequest request) {
        return cart.changeQuantity(CartAccess.requireBuyer(buyerId, role), productId, request.quantity().intValueExact(), false);
    }

    @DeleteMapping("/items/{productId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void removeItem(@RequestHeader(value = USER_ID, required = false) String buyerId,
            @RequestHeader(value = USER_ROLE, required = false) String role, @PathVariable String productId) {
        cart.remove(CartAccess.requireBuyer(buyerId, role), productId);
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void clearCart(@RequestHeader(value = USER_ID, required = false) String buyerId,
            @RequestHeader(value = USER_ROLE, required = false) String role) {
        cart.clear(CartAccess.requireBuyer(buyerId, role));
    }
}