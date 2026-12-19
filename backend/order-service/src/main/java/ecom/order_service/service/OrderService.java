package ecom.order_service.service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import com.mongodb.MongoBulkWriteException;

import ecom.order_service.dto.request.CreateOrderRequest;
import ecom.order_service.dto.response.CreateOrderResponse;
import ecom.order_service.dto.response.StockDeduction;
import ecom.order_service.exception.CheckoutConflictException;
import ecom.order_service.exception.CheckoutConflictException.ItemIssue;
import ecom.order_service.helpers.CheckoutValidator;
import ecom.order_service.helpers.CheckoutValidator.ValidatedCheckout;
import ecom.order_service.model.CartItem;
import ecom.order_service.model.Order;
import ecom.order_service.repository.CartRepository;
import ecom.order_service.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Service
@RequiredArgsConstructor
@Slf4j
public class OrderService {
    private final OrderRepository orderRepository;
    private final CheckoutValidator checkoutValidator;
    private final CartRepository cartRepository;
    private final CartProductClient products;

    public CreateOrderResponse createOrder(String buyerId, CreateOrderRequest request) {
        String checkoutId = UUID.fromString(request.checkoutId()).toString();
        List<Order> savedOrders = orderRepository.findByBuyerIdAndCheckoutIdOrderByIdAsc(buyerId, checkoutId);
        if (!savedOrders.isEmpty()) {
            return CreateOrderResponse.fromOrders(savedOrders);
        }

        ValidatedCheckout validated = checkoutValidator.validateAndGroupItems(buyerId, request.items());
        Instant now = Instant.now();
        List<Order> newOrders = validated.itemsBySeller().values().stream()
                .map(items -> new Order(buyerId, checkoutId, items, request.deliveryAddress(), now))
                .toList();

        deductStock(checkoutId, validated.purchasedItems());
        List<Order> orders = saveOrders(checkoutId, newOrders, validated.purchasedItems());

        try {
            cartRepository.removePurchasedItems(buyerId, validated.purchasedItems(), Instant.now());
        } catch (DataAccessException ex) {
            return CreateOrderResponse.fromOrders(orders, true);
        }
        return CreateOrderResponse.fromOrders(orders);
    }

    public CreateOrderResponse getOrder(String buyerId, String checkoutId) {
        List<Order> orders = orderRepository.findByBuyerIdAndCheckoutIdOrderByIdAsc(buyerId, checkoutId);
        if (orders.isEmpty()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Order was not found.");
        }
        return CreateOrderResponse.fromOrders(orders);
    }

    private void deductStock(String checkoutId, List<CartItem> purchasedItems) {
        List<CartItem> deducted = new ArrayList<>();
        for (CartItem item : purchasedItems) {
            StockDeduction result;
            try {
                result = products.deductStock(item.getProductId(), item.getQuantity());
            } catch (RestClientException ex) {
                throw unconfirmedCheckout(ex);
            }
            if (!result.deducted()) {
                releaseStock(checkoutId, deducted);
                throw new CheckoutConflictException("Review your cart and confirm again.",
                        List.of(new ItemIssue(item.getProductId(), result.message())));
            }
            deducted.add(item);
        }
    }

    private List<Order> saveOrders(String checkoutId, List<Order> newOrders, List<CartItem> deducted) {
        try {
            return orderRepository.insert(newOrders);
        } catch (DataAccessException ex) {
            if (ex.getRootCause() instanceof MongoBulkWriteException rejection
                    && rejection.getWriteConcernError() == null && !rejection.getWriteErrors().isEmpty()) {
                orderRepository.deleteAllById(newOrders.stream().map(Order::getId).toList());
                releaseStock(checkoutId, deducted);
            }
            throw unconfirmedCheckout(ex);
        }
    }

    private void releaseStock(String checkoutId, List<CartItem> deducted) {
        RestClientException releaseFailure = null;
        for (CartItem item : deducted) {
            try {
                products.restoreStock(item.getProductId(), item.getQuantity());
            } catch (RestClientException ex) {
                log.error("Stock release could not be verified for checkout {} and product {}",
                        checkoutId, item.getProductId(), ex);
                releaseFailure = ex;
            }
        }
        if (releaseFailure != null) {
            throw unconfirmedCheckout(releaseFailure);
        }
    }

    private static ResponseStatusException unconfirmedCheckout(RuntimeException ex) {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "Order could not be confirmed. Check your order again later.", ex);
    }
}
