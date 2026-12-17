package ecom.order_service.service;

import java.math.BigDecimal;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import ecom.order_service.dto.request.CreateOrderRequest;
import ecom.order_service.dto.request.CreateOrderRequest.Item;
import ecom.order_service.dto.response.CartResponse;
import ecom.order_service.dto.response.CartResponse.Availability;
import ecom.order_service.dto.response.CreateOrderResponse;
import ecom.order_service.exception.CheckoutConflictException;
import ecom.order_service.exception.CheckoutConflictException.ItemIssue;
import ecom.order_service.helpers.CartHelper;
import ecom.order_service.model.Cart;
import ecom.order_service.model.CartItem;
import ecom.order_service.repository.CartRepository;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class OrderService {
    private final CartRepository cartRepository;
    private final CartHelper cartHelper;

    public CreateOrderResponse createOrder(String buyerId, CreateOrderRequest request) {
        Map<String, CreateOrderRequest.Item> selectedItems = new LinkedHashMap<>();
        for (Item item : request.items()) {
            if (selectedItems.putIfAbsent(item.productId(), item) != null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Product appears more than once: " + item.productId());
            }
        }

        List<ItemIssue> issues = new ArrayList<>();
        List<CartItem> verifiedItems = verifyCartSelection(buyerId, selectedItems, issues);

        List<CartResponse.Item> fetchedProduct = cartHelper.buildCartLines(verifiedItems);

        for (CartResponse.Item product : fetchedProduct) {
            if (product.availability() != Availability.AVAILABLE) {
                issues.add(availabilityIssue(product));
            }

            BigDecimal reviewedPrice = selectedItems.get(product.productId()).reviewedUnitPrice();
            if (product.unitPrice() != null && product.unitPrice().compareTo(reviewedPrice) != 0) {
                issues.add(new ItemIssue(product.productId(), "The unit price changed.", product.unitPrice()));
            }
        }

        if (!issues.isEmpty()) {
            throw new CheckoutConflictException("Review your cart and confirm again.", issues);
        }

        BigDecimal total = fetchedProduct.stream().map(CartResponse.Item::quantityTotalPrice)
                .reduce(BigDecimal.ZERO, BigDecimal::add);

        List<CreateOrderResponse.Item> items = fetchedProduct.stream()
                .map(item -> new CreateOrderResponse.Item(item.productId(), item.productName(), item.quantity(),
                        item.unitPrice(), item.quantityTotalPrice()))
                .toList();
        return new CreateOrderResponse(items, total, request.deliveryAddress().strip(), request.paymentMethod());
    }

    private List<CartItem> verifyCartSelection(String buyerId, Map<String, CreateOrderRequest.Item> selected,
            List<ItemIssue> issues) {
        Cart cart = cartRepository.find(buyerId);
        Map<String, CartItem> cartItems = new HashMap<>();
        if (cart != null) {
            for (CartItem item : cart.getItems()) {
                cartItems.put(item.getProductId(), item);
            }
        }

        List<CartItem> verifiedItemsList = new ArrayList<>();
        for (Item item : selected.values()) {
            CartItem verifiedItem = cartItems.get(item.productId());

            if (verifiedItem == null) {
                issues.add(new ItemIssue(item.productId(), "This item was removed from your cart."));
                continue;
            }
            if (verifiedItem.getQuantity() != item.quantity().intValueExact()) {
                issues.add(new ItemIssue(item.productId(), "Cart quantity changed from %s to %d."
                        .formatted(item.quantity().toPlainString(), verifiedItem.getQuantity())));
            }
            verifiedItemsList.add(verifiedItem);
        }

        return verifiedItemsList;
    }

    private static ItemIssue availabilityIssue(CartResponse.Item item) {
        String message = switch (item.availability()) {
            case DELETED -> "This product was removed from the catalog.";
            case OUT_OF_STOCK -> "This product is out of stock.";
            case INSUFFICIENT_STOCK -> "Only %d in stock.".formatted(item.availableQuantity());
            case AVAILABLE -> throw new IllegalArgumentException("Expected an unavailable item");
        };
        return new ItemIssue(item.productId(), message);
    }
}