package ecom.order_service.controller;

import java.time.Instant;

import org.springframework.data.web.PagedModel;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PatchMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.server.ResponseStatusException;

import ecom.order_service.dto.request.CreateOrderRequest;
import ecom.order_service.dto.request.UpdateStatusRequest;
import ecom.order_service.dto.response.CreateOrderResponse;
import ecom.order_service.dto.response.CreateOrderResponse.SellerOrder;
import ecom.order_service.dto.response.OrderAnalyticsResponse;
import ecom.order_service.model.OrderStatus;
import ecom.order_service.service.OrderService;
import ecom.order_service.service.OrderStatusService;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/orders")
@RequiredArgsConstructor
public class OrderController {
    private final OrderService orderService;
    private final OrderStatusService orderStatusesService;

    @PostMapping("/checkout")
    @ResponseStatus(HttpStatus.CREATED)
    CreateOrderResponse createOrder(@RequestHeader(value = "X-User-Id") String buyerId,
            @RequestHeader(value = "X-User-Role") String role,
            @Valid @RequestBody CreateOrderRequest request) {
        requireUser(buyerId);
        if (!"CLIENT".equals(role)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only buyers can access checkout orders.");
        }
        return orderService.createOrder(buyerId, request);
    }

    @GetMapping
    @ResponseStatus(HttpStatus.OK)
    PagedModel<SellerOrder> getOrders(@RequestHeader("X-User-Id") String userId,
            @RequestHeader("X-User-Role") String role, @RequestParam(defaultValue = "0") int page,
            @RequestParam(defaultValue = "20") int size,
            @RequestParam(required = false) OrderStatus status,
            @RequestParam(required = false) Instant createdFrom,
            @RequestParam(required = false) Instant createdBefore) {
        requireUser(userId);
        return new PagedModel<>(orderService.getOrders(userId, role, page, size, status, createdFrom, createdBefore));
    }

    @GetMapping("/analytics")
    OrderAnalyticsResponse getOrderAnalytics(@RequestHeader("X-User-Id") String userId,
            @RequestHeader("X-User-Role") String role) {
        requireUser(userId);
        return orderService.getOrderAnalytics(userId, role);
    }

    @GetMapping("/{orderId}")
    @ResponseStatus(HttpStatus.OK)
    SellerOrder getOrderDetails(@PathVariable String orderId, @RequestHeader("X-User-Id") String userId,
            @RequestHeader("X-User-Role") String role) {
        requireUser(userId);
        return orderService.getOrderDetails(userId, role, orderId);
    }

    @DeleteMapping("/{orderId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void removeFromHistory(@PathVariable String orderId, @RequestHeader("X-User-Id") String buyerId,
            @RequestHeader("X-User-Role") String role) {
        requireUser(buyerId);
        if (!"CLIENT".equals(role)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only buyers can remove orders from history.");
        }
        orderService.removeFromHistory(buyerId, orderId);
    }

    @PostMapping("/{orderId}/redo")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    void redoOrder(@PathVariable String orderId, @RequestHeader("X-User-Id") String buyerId,
            @RequestHeader("X-User-Role") String role) {
        requireUser(buyerId);
        if (!"CLIENT".equals(role)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only buyers can redo orders.");
        }
        orderService.redoOrder(buyerId, orderId);
    }

    @PatchMapping("/status")
    SellerOrder changeStatus(@RequestHeader("X-User-Id") String userId,
            @RequestHeader("X-User-Role") String role, @Valid @RequestBody UpdateStatusRequest request) {
        requireUser(userId);
        return orderStatusesService.changeStatus(userId, role, request);
    }

    private static void requireUser(String userId) {
        if (userId == null || userId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.UNAUTHORIZED, "Sign in to access orders.");
        }
    }
}
