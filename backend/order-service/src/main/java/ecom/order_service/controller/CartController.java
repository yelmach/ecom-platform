package ecom.order_service.controller;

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

import ecom.order_service.dto.request.AddCartItemRequest;
import ecom.order_service.dto.request.UpdateItemQuantityRequest;
import ecom.order_service.dto.response.CartResponse;
import ecom.order_service.exception.CartException;
import ecom.order_service.service.CartService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/cart")
@RequiredArgsConstructor
public class CartController {

    private static final String BUYER_ID = "X-User-Id";
    private static final String ROLE = "X-User-Role";

    private final CartService cartService;

    @GetMapping
    @ResponseStatus(HttpStatus.OK)
    CartResponse getCart(@RequestHeader(value = BUYER_ID) String buyerId, @RequestHeader(value = ROLE) String role) {
        return cartService.getCart(buyerRoleVerification(buyerId, role));
    }

    @PostMapping("/items")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void addToCart(@RequestHeader(value = BUYER_ID) String buyerId, @RequestHeader(value = ROLE) String role,
            @Valid @RequestBody AddCartItemRequest request) {
        cartService.addToCart(buyerRoleVerification(buyerId, role), request);
    }

    @PatchMapping("/items/{productId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void updateItemQuantity(@RequestHeader(value = BUYER_ID) String buyerId, @RequestHeader(value = ROLE) String role,
            @PathVariable String productId, @Valid @RequestBody UpdateItemQuantityRequest request) {
        cartService.updateItemQuantity(buyerRoleVerification(buyerId, role), productId,
                request.quantity().intValueExact());
    }

    @DeleteMapping("/items/{productId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void removeItem(@RequestHeader(value = BUYER_ID) String buyerId, @RequestHeader(value = ROLE) String role,
            @PathVariable String productId) {
        cartService.remove(buyerRoleVerification(buyerId, role), productId);
    }

    @DeleteMapping
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void clearCart(@RequestHeader(value = BUYER_ID) String buyerId,
            @RequestHeader(value = ROLE) String role) {
        cartService.clearCart(buyerRoleVerification(buyerId, role));
    }

    private String buyerRoleVerification(String buyerId, String role) {
        if (buyerId == null || buyerId.isBlank()) {
            throw new CartException(HttpStatus.UNAUTHORIZED, "Sign in to use your cart.");
        }
        if (!"CLIENT".equals(role)) {
            throw new CartException(HttpStatus.FORBIDDEN, "Only buyers can use the cart.");
        }
        return buyerId;
    }
}
