package ecom.order_service.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import ecom.order_service.dto.checkout.CheckoutLine;
import ecom.order_service.dto.request.CreateOrderRequest;
import ecom.order_service.dto.response.CreateOrderResponse;
import ecom.order_service.dto.response.CreateOrderResponse.LineIssue;
import ecom.order_service.dto.response.CreateOrderResponse.Status;
import ecom.order_service.exception.CartException;
import ecom.order_service.model.Cart;
import ecom.order_service.model.Order;
import ecom.order_service.model.OrderItem;
import ecom.order_service.repository.CartRepository;
import ecom.order_service.repository.OrderRepository;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class CheckoutOrders {
    private final CartRepository carts;
    private final OrderRepository orders;
    private final CartProductClient products;

    public CreateOrderResponse findSavedCheckout(String buyerId, UUID checkoutId) {
        List<Order> saved = orders.findCheckout(buyerId, checkoutId.toString());
        if (carts.checkoutInProgress(buyerId)) {
            throw new CartException(HttpStatus.CONFLICT, "Checkout is in progress. Try confirming again shortly.");
        }
        if (saved.isEmpty()) {
            return null;
        }
        // A seller order may have been inserted before the rest of the checkout finished.
        saved = orders.findCheckout(buyerId, checkoutId.toString());
        return saved.isEmpty() ? null : confirmation(checkoutId, saved);
    }

    public CreateOrderResponse place(Cart cart, CreateOrderRequest request, List<CheckoutLine> lines) {
        String buyerId = cart.getBuyerId();
        UUID checkoutId = request.checkoutId();
        String operationId = UUID.randomUUID().toString();
        if (!carts.claim(cart, operationId)) {
            var saved = findSavedCheckout(buyerId, checkoutId);
            if (saved != null) {
                return saved;
            }
            throw new CartException(HttpStatus.CONFLICT, "Your cart changed while confirming. Review it and try again.");
        }

        List<Order> existing;
        try {
            existing = orders.findCheckout(buyerId, checkoutId.toString());
        } catch (RuntimeException failure) {
            carts.release(buyerId, operationId);
            throw failure;
        }
        if (!existing.isEmpty()) {
            carts.release(buyerId, operationId);
            return confirmation(checkoutId, existing);
        }

        List<OrderItem> attempted = new ArrayList<>();
        OrderItem unavailable;
        try {
            unavailable = deductStock(lines, operationId, attempted);
        } catch (RuntimeException failure) {
            restoreStock(operationId, attempted);
            carts.release(buyerId, operationId);
            throw failure;
        }
        if (unavailable != null) {
            restoreStock(operationId, attempted);
            carts.release(buyerId, operationId);
            var issue = new LineIssue(unavailable.getProductId(), unavailable.getProductName(),
                    "This product no longer has enough stock.");
            return new CreateOrderResponse(checkoutId, Status.CART_CHANGED,
                    "Some selected items changed. Review your cart to continue.", List.of(), null, List.of(), List.of(issue));
        }

        List<Order> saved;
        try {
            saved = saveOrders(buyerId, request, attempted);
        } catch (RuntimeException failure) {
            orders.removeCheckoutOrders(buyerId, checkoutId.toString());
            restoreStock(operationId, attempted);
            carts.release(buyerId, operationId);
            throw failure;
        }

        var purchased = lines.stream().map(CheckoutLine::cartItem).toList();
        if (!carts.finish(buyerId, operationId, purchased, Instant.now())) {
            throw new CartException(HttpStatus.SERVICE_UNAVAILABLE, "Checkout could not be finalized.");
        }
        return confirmation(checkoutId, saved);
    }

    private OrderItem deductStock(List<CheckoutLine> lines, String operationId, List<OrderItem> attempted) {
        for (CheckoutLine line : lines) {
            var item = line.orderItem();
            attempted.add(item);
            if (!products.deduct(item.getProductId(), operationId, item.getQuantity())) {
                return item;
            }
        }
        return null;
    }

    private void restoreStock(String operationId, List<OrderItem> attempted) {
        for (OrderItem item : attempted) {
            products.restore(item.getProductId(), operationId, item.getQuantity());
        }
    }

    private List<Order> saveOrders(String buyerId, CreateOrderRequest request, List<OrderItem> items) {
        var bySeller = items.stream().collect(Collectors.groupingBy(OrderItem::getSellerId));
        var saved = new ArrayList<Order>();
        Instant now = Instant.now();
        for (var seller : bySeller.entrySet()) {
            var order = Order.pending(buyerId, request.checkoutId().toString(), seller.getKey(),
                    seller.getValue(), request.deliveryAddress().trim(), now);
            saved.add(orders.saveSellerOrder(order));
        }
        return saved;
    }

    private CreateOrderResponse confirmation(UUID checkoutId, List<Order> saved) {
        var ids = saved.stream().map(order -> order.getId().toHexString()).toList();
        var total = saved.stream().map(Order::getTotalAmount).reduce(BigDecimal.ZERO, BigDecimal::add);
        return new CreateOrderResponse(checkoutId, Status.SAVED, "Checkout complete.",
                List.of(), total, ids, List.of());
    }
}
