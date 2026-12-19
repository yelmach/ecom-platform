package ecom.order_service.controller;

import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import ecom.order_service.dto.request.CreateOrderRequest;
import ecom.order_service.dto.response.CreateOrderResponse;
import ecom.order_service.service.OrderService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/orders")
@RequiredArgsConstructor
public class OrderController {
    private final OrderService orderService;

    @PostMapping("/checkout")
    @ResponseStatus(HttpStatus.CREATED)
    CreateOrderResponse createOrder(@RequestHeader(value = "X-User-Id") String buyerId,
            @RequestHeader(value = "X-User-Role") String role,
            @Valid @RequestBody CreateOrderRequest request) {
        requireBuyer(buyerId, role);
        return orderService.createOrder(buyerId, request);
    }

    @GetMapping
    @ResponseStatus(HttpStatus.OK)
    CreateOrderResponse getOrder(@RequestHeader("X-User-Id") String buyerId,
            @RequestHeader("X-User-Role") String role, @RequestParam UUID checkoutId) {
        requireBuyer(buyerId, role);
        return orderService.getOrder(buyerId, checkoutId.toString());
    }

    private static void requireBuyer(String buyerId, String role) {
        if (buyerId == null || buyerId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sign in to access orders.");
        }
        if (!"CLIENT".equals(role)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only buyers can access checkout orders.");
        }
    }
}
