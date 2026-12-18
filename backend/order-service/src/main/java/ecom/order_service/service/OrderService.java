package ecom.order_service.service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import ecom.order_service.dto.request.CreateOrderRequest;
import ecom.order_service.dto.response.CreateOrderResponse;
import ecom.order_service.helpers.CheckoutValidator;
import ecom.order_service.model.Order;
import ecom.order_service.model.OrderItem;
import ecom.order_service.repository.OrderRepository;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class OrderService {
    private final OrderRepository orderRepository;
    private final CheckoutValidator checkoutValidator;

    public CreateOrderResponse createOrder(String buyerId, CreateOrderRequest request) {
        String checkoutId = UUID.fromString(request.checkoutId()).toString();
        List<Order> savedOrders = orderRepository.findByBuyerIdAndCheckoutIdOrderByIdAsc(buyerId, checkoutId);
        if (!savedOrders.isEmpty()) {
            return CreateOrderResponse.fromOrders(savedOrders);
        }

        Map<String, List<OrderItem>> itemsBySeller = checkoutValidator.validateAndGroupItems(buyerId, request.items());
        if (savedOrders.stream().flatMap(order -> order.getItems().stream())
                .map(OrderItem::getSellerId).anyMatch(itemsBySeller::containsKey)) {
            throw changedCheckout();
        }

        Instant now = Instant.now();
        List<Order> newOrders = itemsBySeller.values().stream()
                .map(items -> new Order(buyerId, checkoutId, items, request.deliveryAddress(), now)).toList();
        return saveOrders(buyerId, checkoutId, savedOrders, newOrders);
    }

    private CreateOrderResponse saveOrders(String buyerId, String checkoutId, List<Order> savedOrders,
            List<Order> newOrders) {
        try {
            var orders = new ArrayList<>(savedOrders);
            orders.addAll(orderRepository.insert(newOrders));
            return CreateOrderResponse.fromOrders(orders);
        } catch (DuplicateKeyException ex) {
            List<Order> existing = orderRepository.findByBuyerIdAndCheckoutIdOrderByIdAsc(buyerId, checkoutId);
            if (!existing.isEmpty()) {
                return CreateOrderResponse.fromOrders(existing);
            }
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Checkout is still being saved. Try again.", ex);
        }
    }

    private static ResponseStatusException changedCheckout() {
        return new ResponseStatusException(HttpStatus.CONFLICT,
                "This checkout has already started. Retry with the original selection and delivery address.");
    }
}
