package ecom.order_service.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import ecom.order_service.dto.request.CreateOrderRequest;
import ecom.order_service.dto.request.CreateOrderRequest.Item;
import ecom.order_service.dto.response.CartResponse.Availability;
import ecom.order_service.dto.response.CreateOrderResponse;
import ecom.order_service.dto.response.ProductDetails;
import ecom.order_service.exception.CheckoutConflictException;
import ecom.order_service.exception.CheckoutConflictException.ItemIssue;
import ecom.order_service.helpers.CartHelper;
import ecom.order_service.model.Cart;
import ecom.order_service.model.CartItem;
import ecom.order_service.model.Order;
import ecom.order_service.model.OrderItem;
import ecom.order_service.repository.CartRepository;
import ecom.order_service.repository.OrderRepository;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class OrderService {
    private final CartRepository cartRepository;
    private final CartHelper cartHelper;
    private final OrderRepository orderRepository;
    private final CartProductClient products;

    public CreateOrderResponse createOrder(String buyerId, CreateOrderRequest request) {
        String checkoutId = UUID.fromString(request.checkoutId()).toString();
        List<Order> savedOrders = orderRepository.findByBuyerIdAndCheckoutIdOrderByIdAsc(buyerId, checkoutId);
        if (!savedOrders.isEmpty()) {
            return CreateOrderResponse.fromOrders(savedOrders);
        }

        Map<String, List<OrderItem>> itemsBySeller = validateAndGroupItems(buyerId, request.items());
        if (savedOrders.stream().flatMap(order -> order.getItems().stream())
                .map(OrderItem::getSellerId).anyMatch(itemsBySeller::containsKey)) {
            throw changedCheckout();
        }

        Instant now = Instant.now();
        List<Order> newOrders = itemsBySeller.values().stream()
                .map(items -> new Order(buyerId, checkoutId, request.items().size(), items, request.deliveryAddress(),
                        now))
                .toList();
        return saveOrders(buyerId, checkoutId, savedOrders, newOrders);
    }

    private Map<String, List<OrderItem>> validateAndGroupItems(String buyerId, List<Item> requestedItems) {
        List<ItemIssue> issues = new ArrayList<>();

        Map<String, Item> selected = new LinkedHashMap<>();
        for (Item selectedItem : requestedItems) {
            if (selected.putIfAbsent(selectedItem.productId(), selectedItem) != null) {
                throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                        "Product appears more than once: " + selectedItem.productId());
            }
        }

        List<CartItem> verifiedItems = verifyCartSelection(buyerId, requestedItems, issues);

        List<String> productIds = verifiedItems.stream().map(CartItem::getProductId).distinct().toList();
        Map<String, ProductDetails> catalog = productIds.isEmpty() ? Map.of() : products.findAll(productIds);

        Map<String, List<OrderItem>> itemsBySeller = new LinkedHashMap<>();

        for (CartItem item : verifiedItems) {
            Item reviewed = selected.get(item.getProductId());
            validateAndAddItem(item, reviewed, catalog, issues, itemsBySeller);
        }

        if (!issues.isEmpty()) {
            throw new CheckoutConflictException("Review your cart and confirm again.", issues);
        }
        return itemsBySeller;
    }

    private void validateAndAddItem(CartItem item, Item selectedItems,
            Map<String, ProductDetails> catalog, List<ItemIssue> issues,
            Map<String, List<OrderItem>> itemsBySeller) {

        String productId = item.getProductId();
        ProductDetails product = catalog.get(productId);
        Availability availability = cartHelper.availability(item.getQuantity(), product);
        if (availability != Availability.AVAILABLE) {
            issues.add(availabilityIssue(productId, availability, product));
        }
        if (product == null) {
            return;
        }

        BigDecimal unitPrice = cartHelper.unitPrice(product);
        boolean priceChanged = unitPrice.compareTo(selectedItems.reviewedUnitPrice()) != 0;
        if (priceChanged) {
            issues.add(new ItemIssue(productId, "The unit price changed.", unitPrice));
        }
        if (availability == Availability.AVAILABLE && !priceChanged
                && item.getQuantity() == selectedItems.quantity().intValueExact()) {
            addItemForSeller(item, product, unitPrice, issues, itemsBySeller);
        }
    }

    private static void addItemForSeller(CartItem item, ProductDetails product, BigDecimal unitPrice,
            List<ItemIssue> issues, Map<String, List<OrderItem>> itemsBySeller) {
        String sellerId = product.sellerId();
        if (sellerId == null || sellerId.isBlank()) {
            issues.add(new ItemIssue(item.getProductId(), "The seller could not be verified."));
            return;
        }

        itemsBySeller.computeIfAbsent(sellerId, ignored -> new ArrayList<>())
                .add(new OrderItem(item.getProductId(), sellerId, product.name(), product.category(),
                        item.getQuantity(), unitPrice));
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

    private List<CartItem> verifyCartSelection(String buyerId, List<Item> selected, List<ItemIssue> issues) {
        Cart cart = cartRepository.find(buyerId);
        Map<String, CartItem> cartItems = new HashMap<>();
        if (cart != null) {
            for (CartItem item : cart.getItems()) {
                cartItems.put(item.getProductId(), item);
            }
        }

        List<CartItem> verifiedItemsList = new ArrayList<>();
        for (Item item : selected) {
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

    private static ItemIssue availabilityIssue(String productId, Availability availability, ProductDetails product) {
        String message = switch (availability) {
            case DELETED -> "This product was removed from the catalog.";
            case OUT_OF_STOCK -> "This product is out of stock.";
            case INSUFFICIENT_STOCK -> "Only %d in stock.".formatted(product.availableQuantity());
            case AVAILABLE -> throw new IllegalArgumentException("Expected an unavailable item");
        };
        return new ItemIssue(productId, message);
    }
}
