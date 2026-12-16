package ecom.order_service.controller;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import ecom.order_service.dto.request.CreateOrderRequest;
import ecom.order_service.dto.response.CreateOrderResponse;
import ecom.order_service.dto.response.CreateOrderResponse.Status;
import ecom.order_service.exception.CartException;
import ecom.order_service.service.CheckoutService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/orders")
@RequiredArgsConstructor
public class OrderController {

    private final CheckoutService checkoutService;

    @PostMapping
    ResponseEntity<CreateOrderResponse> createOrder(@RequestHeader("X-User-Id") String buyerId,
            @RequestHeader("X-User-Role") String role, @Valid @RequestBody CreateOrderRequest request) {
        if (buyerId.isBlank()) {
            throw new CartException(HttpStatus.UNAUTHORIZED, "Sign in to check out.");
        }
        if (!"CLIENT".equals(role)) {
            throw new CartException(HttpStatus.FORBIDDEN, "Only buyers can check out.");
        }

        var result = checkoutService.createOrder(buyerId, request);
        var status = result.status() == Status.SAVED ? HttpStatus.CREATED : HttpStatus.CONFLICT;
        return ResponseEntity.status(status).body(result);
    }
}
