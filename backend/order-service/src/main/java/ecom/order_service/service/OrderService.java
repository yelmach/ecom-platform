package ecom.order_service.service;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Date;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

import org.bson.Document;
import org.bson.types.ObjectId;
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
import ecom.order_service.dto.response.OrderAnalyticsResponse;
import ecom.order_service.dto.response.OrderAnalyticsResponse.CategoryRanking;
import ecom.order_service.dto.response.OrderAnalyticsResponse.ProductRanking;
import ecom.order_service.dto.response.OrderAnalyticsResponse.SellerProductRanking;
import ecom.order_service.dto.response.ProductDetails;
import ecom.order_service.helpers.CheckoutValidator;
import ecom.order_service.helpers.CheckoutValidator.ValidatedCheckout;
import ecom.order_service.model.Cart;
import ecom.order_service.model.CartItem;
import ecom.order_service.model.Order;
import ecom.order_service.model.OrderItem;
import ecom.order_service.model.OrderStatus;
import ecom.order_service.repository.CartRepository;
import ecom.order_service.repository.OrderRepository;
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Service
@RequiredArgsConstructor
@Slf4j
public class OrderService {
    private static final int ANALYTICS_RANKING_LIMIT = 5;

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

    public Page<SellerOrder> getOrders(String userId, String role, int page, int size, OrderStatus status,
            Instant createdFrom, Instant createdBefore) {
        if (page < 0 || size < 1 || size > 100) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "Page must be zero or greater and size must be between 1 and 100.");
        }
        if (createdFrom != null && createdBefore != null && !createdFrom.isBefore(createdBefore)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST,
                    "The start date must be before the end boundary.");
        }

        Document filters = switch (role) {
            case "CLIENT" -> new Document("buyerId", userId).append("hiddenFromBuyer", new Document("$ne", true));
            case "SELLER" -> new Document("items.sellerId", userId)
                    .append("items", new Document("$not",
                            new Document("$elemMatch", new Document("sellerId", new Document("$ne", userId)))));
            default -> throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You cannot access order history.");
        };
        if (status != null) {
            filters.append("status", status.name());
        }
        if (createdFrom != null || createdBefore != null) {
            Document range = new Document();
            if (createdFrom != null) {
                range.append("$gte", Date.from(createdFrom));
            }
            if (createdBefore != null) {
                range.append("$lt", Date.from(createdBefore));
            }
            filters.append("createdAt", range);
        }

        PageRequest pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt", "id"));
        return orderRepository.findOrdersByFilters(filters, pageable).map(SellerOrder::sellerOrder);
    }

    public OrderAnalyticsResponse getOrderAnalytics(String userId, String role) {
        return switch (role) {
            case "CLIENT" -> buyerAnalytics(
                    orderRepository.findByBuyerIdAndStatusOrderByCreatedAtDescIdDesc(userId, OrderStatus.DELIVERED));
            case "SELLER" -> sellerAnalytics(userId,
                    orderRepository.findByItemsSellerIdAndStatusOrderByCreatedAtDescIdDesc(userId, OrderStatus.DELIVERED));
            default -> throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You cannot access order analytics.");
        };
    }

    private static OrderAnalyticsResponse buyerAnalytics(List<Order> orders) {
        BigDecimal totalSpent = BigDecimal.ZERO;
        Map<String, ProductRanking> products = new HashMap<>();
        Map<String, Long> categories = new HashMap<>();
        //reads each item to calculate the product and category ranking
        for (Order order : orders) {
            totalSpent = totalSpent.add(order.getTotalAmount());
            for (OrderItem item : order.getItems()) {
                addProductRanking(products, item, itemTotal(item));
                // Count units per category, including items without a saved category.
                String category = item.getCategory();
                categories.merge(category == null || category.isBlank() ? "uncategorized" : category,
                        (long) item.getQuantity(), Long::sum);
            }
        }

        List<CategoryRanking> topCategories = categories.entrySet().stream()
                .map(entry -> new CategoryRanking(entry.getKey(), entry.getValue()))
                .sorted(Comparator.comparingLong(CategoryRanking::unitsPurchased).reversed()
                        .thenComparing(CategoryRanking::category))
                .limit(ANALYTICS_RANKING_LIMIT)
                .toList();
        return new OrderAnalyticsResponse(orders.size(), totalSpent, rankProducts(products), topCategories,
                null, null, null);
    }

    private static OrderAnalyticsResponse sellerAnalytics(String sellerId, List<Order> orders) {
        BigDecimal revenue = BigDecimal.ZERO;
        long unitsSold = 0;
        Map<String, ProductRanking> products = new HashMap<>();
        for (Order order : orders) {
            for (OrderItem item : order.getItems()) {
                if (!sellerId.equals(item.getSellerId())) {
                    continue;
                }
                BigDecimal quantityTotalPrice = itemTotal(item);
                revenue = revenue.add(quantityTotalPrice);
                unitsSold += item.getQuantity();
                addProductRanking(products, item, quantityTotalPrice);
            }
        }

        List<SellerProductRanking> bestSellingProducts = rankProducts(products).stream()
                .map(product -> new SellerProductRanking(product.productId(), product.productName(),
                        product.unitsPurchased(), product.totalSpent()))
                .toList();
        return new OrderAnalyticsResponse(orders.size(), null, null, null, revenue, unitsSold, bestSellingProducts);
    }

    private static BigDecimal itemTotal(OrderItem item) {
        return item.getUnitPrice().multiply(BigDecimal.valueOf(item.getQuantity()));
    }

    private static void addProductRanking(Map<String, ProductRanking> products, OrderItem item, BigDecimal lineTotal) {
        var purchase = new ProductRanking(item.getProductId(), item.getProductName(), item.getQuantity(), lineTotal);
        // Orders arrive newest first, so keep the name from the newest purchase.
        products.merge(item.getProductId(), purchase, (current, added) ->
                new ProductRanking(current.productId(), current.productName(),
                        current.unitsPurchased() + added.unitsPurchased(),
                        current.totalSpent().add(added.totalSpent())));
    }

    private static List<ProductRanking> rankProducts(Map<String, ProductRanking> products) {
        return products.values().stream()
                .sorted(Comparator.comparingLong(ProductRanking::unitsPurchased).reversed()
                        .thenComparing(ProductRanking::productId))
                .limit(ANALYTICS_RANKING_LIMIT)
                .toList();
    }

    public SellerOrder getOrderDetails(String userId, String role, String orderId) {
        ObjectId id = parseOrderId(orderId);
        var visibleOrder = switch (role) {
            case "CLIENT" -> orderRepository.findByIdAndBuyerId(id, userId)
                    .filter(order -> !order.isHiddenFromBuyer());
            case "SELLER" -> orderRepository.findById(id)
                    .filter(order -> !order.getItems().isEmpty()
                            && order.getItems().stream().allMatch(item -> userId.equals(item.getSellerId())));
            default -> throw new ResponseStatusException(HttpStatus.FORBIDDEN, "You cannot access order details.");
        };
        return visibleOrder.map(SellerOrder::withDetails)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order was not found."));
    }

    public void removeFromHistory(String buyerId, String orderId) {
        Order order = findBuyerOrder(buyerId, orderId);
        if (order.getStatus() != OrderStatus.DELIVERED && order.getStatus() != OrderStatus.CANCELLED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Only delivered or cancelled orders can be removed from history.");
        }
        orderRepository.hideFromBuyerHistory(order.getId(), buyerId, order.getStatus());
    }

    public void redoOrder(String buyerId, String orderId) {
        Order order = findBuyerOrder(buyerId, orderId);
        if (order.isHiddenFromBuyer()) {
            throw new ResponseStatusException(HttpStatus.NOT_FOUND, "Order was not found.");
        }
        if (order.getStatus() != OrderStatus.DELIVERED && order.getStatus() != OrderStatus.CANCELLED) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "Only delivered or cancelled orders can be redone.");
        }

        List<String> productIds = order.getItems().stream().map(OrderItem::getProductId).distinct().toList();
        Map<String, ProductDetails> products = productsClient.findAll(productIds);
        Cart cartSnapshot = cartRepository.find(buyerId);
        Map<String, CartItem> items = new LinkedHashMap<>();
        if (cartSnapshot != null) {
            cartSnapshot.getItems().forEach(item -> items.put(item.getProductId(), item));
        }

        List<Map<String, String>> issues = new ArrayList<>();
        for (OrderItem ordered : order.getItems()) {
            String productId = ordered.getProductId();
            CartItem inCart = items.get(productId);
            long quantity = (long) ordered.getQuantity() + (inCart == null ? 0 : inCart.getQuantity());
            ProductDetails product = products.get(productId);
            String issue = redoStockIssue(product, quantity);
            if (issue != null) {
                issues.add(Map.of("productId", productId, "productName", ordered.getProductName(), "message", issue));
            } else {
                items.put(productId, new CartItem(productId, (int) quantity, UUID.randomUUID().toString()));
            }
        }

        if (!issues.isEmpty()) {
            var conflict = new ResponseStatusException(HttpStatus.CONFLICT,
                    "Some items could not be added. Your cart is unchanged.");
            conflict.getBody().setProperty("items", issues);
            throw conflict;
        }
        if (!cartRepository.saveRedoItems(buyerId, cartSnapshot, List.copyOf(items.values()), Instant.now())) {
            throw new ResponseStatusException(HttpStatus.CONFLICT,
                    "Your cart changed while adding these items. Try Redo order again.");
        }
    }

    private static String redoStockIssue(ProductDetails product, long quantity) {
        if (product == null) {
            return "This product is no longer available.";
        }
        if (product.availableQuantity() == 0) {
            return "This product is out of stock.";
        }
        if (quantity > product.availableQuantity()) {
            return "Only %d in stock. You need %d including the items already in your cart."
                    .formatted(product.availableQuantity(), quantity);
        }
        return null;
    }

    private Order findBuyerOrder(String buyerId, String orderId) {
        return orderRepository.findByIdAndBuyerId(parseOrderId(orderId), buyerId)
                .orElseThrow(() -> new ResponseStatusException(HttpStatus.NOT_FOUND, "Order was not found."));
    }

    private static ObjectId parseOrderId(String orderId) {
        if (!ObjectId.isValid(orderId)) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "Invalid order ID.");
        }
        return new ObjectId(orderId);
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
