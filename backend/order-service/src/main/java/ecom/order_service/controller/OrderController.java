package ecom.order_service.controller;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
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

    @PostMapping
    CreateOrderResponse createOrder(@RequestHeader(value = "X-User-Id") String buyerId,
            @RequestHeader(value = "X-User-Role") String role,
            @Valid @RequestBody CreateOrderRequest request) {
        if (buyerId == null || buyerId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sign in to place an order.");
        }
        if (!"CLIENT".equals(role)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only buyers can place orders.");
        }
        return orderService.createOrder(buyerId, request);
    }
}
