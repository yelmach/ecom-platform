package ecom.order_service.service;

import org.bson.types.ObjectId;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import ecom.order_service.dto.request.UpdateStatusRequest;
import ecom.order_service.dto.response.CreateOrderResponse.SellerOrder;
import ecom.order_service.model.Order;
import ecom.order_service.model.OrderStatus;
import ecom.order_service.repository.OrderRepository;
import ecom.order_service.repository.OrderStatusRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Service
@RequiredArgsConstructor
@Slf4j
public class OrderStatusService {
    private final OrderRepository orders;
    private final OrderStatusRepository orderStatusRepository;
    private final CartProductClient products;

    public SellerOrder changeStatus(String userId, String role, UpdateStatusRequest request) {
        if (!"CLIENT".equals(role) && !"SELLER".equals(role)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You cannot change order statuses.");
        }

        if (!ObjectId.isValid(request.orderId())) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid order ID.");
        }

        ObjectId orederId = new ObjectId(request.orderId());
        Order order = findOwnedOrder(orederId, userId, role);

        if (request.status() == OrderStatus.CANCELLED) {
            return cancel(order, userId, role);
        }

        if (!"SELLER".equals(role)) {
            throw new ResponseStatusException(HttpStatus.FORBIDDEN, "Only the seller can ship or deliver an order.");
        }

        OrderStatus expected = switch (request.status()) {
            case SHIPPED -> OrderStatus.IN_PROCESS;
            case DELIVERED -> OrderStatus.SHIPPED;
            default -> throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Unsupported target order status.");
        };
        Order updated = orderStatusRepository.changeStatus(orederId, expected, request.status(), userId, null)
                .orElseThrow(OrderStatusService::statusConflict);
        return SellerOrder.sellerOrder(updated);
    }

    private SellerOrder cancel(Order order, String userId, String role) {
        ObjectId orderId = order.getId();
        if (order.getStatus() == OrderStatus.IN_PROCESS && order.getCancellationRequestedBy() == null) {
            order = orderStatusRepository.startCancellation(orderId, userId).orElseGet(() -> findOwnedOrder(orderId, userId, role));
        }
        if (order.getStatus() == OrderStatus.CANCELLED) {
            var conflict = new ResponseStatusException(HttpStatus.CONFLICT, "This order has already been cancelled.");
            conflict.getBody().setProperty("orderStatus", OrderStatus.CANCELLED.name());
            throw conflict;
        }

        String requester = order.getCancellationRequestedBy();
        if (order.getStatus() != OrderStatus.IN_PROCESS || requester == null) {
            throw statusConflict();
        }

        try {
            products.restoreCancelledOrderStock(orderId.toHexString(), order.getItems());
        } catch (RestClientException ex) {
            log.warn("Stock restoration for cancelled order {} must be retried", orderId, ex);
            throw new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE,
                    "Cancellation is in progress. Retry to finish restoring stock.", ex);
        }

        Order updated = orderStatusRepository.changeStatus(orderId, OrderStatus.IN_PROCESS, OrderStatus.CANCELLED,
                requester, requester).orElseGet(() -> findCompletedCancellation(orderId, userId, role));
        return SellerOrder.sellerOrder(updated);
    }

    private Order findCompletedCancellation(ObjectId id, String userId, String role) {
        Order order = findOwnedOrder(id, userId, role);
        if (order.getStatus() == OrderStatus.CANCELLED) {
            return order;
        }
        throw statusConflict();
    }

    private Order findOwnedOrder(ObjectId id, String userId, String role) {
        return orders.findById(id)
                .filter(order -> "CLIENT".equals(role) ? userId.equals(order.getBuyerId())
                        : !order.getItems().isEmpty()
                                && order.getItems().stream().allMatch(item -> userId.equals(item.getSellerId())))
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order was not found."));
    }

    private static ResponseStatusException statusConflict() {
        return new ResponseStatusException(HttpStatus.CONFLICT, "The order status has changed. Review the order again.");
    }
}
