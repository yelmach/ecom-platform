package ecom.order_service.service;

import java.time.Instant;
import java.util.List;
import java.util.UUID;

import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import com.mongodb.MongoBulkWriteException;

import ecom.order_service.dto.request.CreateOrderRequest;
import ecom.order_service.dto.response.CreateOrderResponse;
import ecom.order_service.dto.response.CreateOrderResponse.SellerOrder;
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
    private final CartProductClient productsClient;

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

        try {
            productsClient.deductStock(validated.purchasedItems());
        } catch (RestClientException ex) {
            throw unconfirmedCheckout(ex);
        }
        List<Order> orders = saveOrders(checkoutId, newOrders, validated.purchasedItems());

        try {
            cartRepository.removePurchasedItems(buyerId, validated.purchasedItems(), Instant.now());
        } catch (DataAccessException ex) {
            return CreateOrderResponse.fromOrders(orders, true);
        }
        return CreateOrderResponse.fromOrders(orders);
    }

    public Page<SellerOrder> getOrders(String userId, String role, int page, int size) {
        if (page < 0 || size < 1 || size > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Page must be zero or greater and size must be between 1 and 100.");
        }
        PageRequest pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt", "id"));
        Page<Order> orders = switch (role) {
            case "CLIENT" -> orderRepository.findByBuyerId(userId, pageable);
            case "SELLER" -> orderRepository.findBySellerId(userId, pageable);
            default -> throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You cannot access order history.");
        };
        return orders.map(SellerOrder::sellerOrder);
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
        try {
            productsClient.restoreStock(deducted);
        } catch (RestClientException ex) {
            log.error("Stock release could not be verified for checkout {}", checkoutId, ex);
            throw unconfirmedCheckout(ex);
        }
    }

    private static ResponseStatusException unconfirmedCheckout(RuntimeException ex) {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                "Order could not be confirmed. Check your order again later.", ex);
    }
}
