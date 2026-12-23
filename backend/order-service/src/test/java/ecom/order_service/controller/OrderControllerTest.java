package ecom.order_service.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.patch;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Date;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;

import org.bson.BsonDocument;
import org.bson.Document;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Sort;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;
import org.springframework.web.server.ResponseStatusException;

import com.mongodb.MongoBulkWriteException;
import com.mongodb.ServerAddress;
import com.mongodb.bulk.BulkWriteError;
import com.mongodb.bulk.BulkWriteResult;

import ecom.order_service.dto.request.UpdateStatusRequest;
import ecom.order_service.dto.response.ProductDetails;
import ecom.order_service.exception.GlobalExceptionHandler;
import ecom.order_service.helpers.CartHelper;
import ecom.order_service.helpers.CheckoutValidator;
import ecom.order_service.model.Cart;
import ecom.order_service.model.CartItem;
import ecom.order_service.model.Order;
import ecom.order_service.model.OrderItem;
import ecom.order_service.model.OrderStatus;
import ecom.order_service.model.OrderStatusEvent;
import ecom.order_service.repository.CartRepository;
import ecom.order_service.repository.OrderRepository;
import ecom.order_service.service.CartProductClient;
import ecom.order_service.service.OrderService;
import ecom.order_service.service.OrderStatusService;

class OrderControllerTest {

    private static final String CHECKOUT_ID = "2f63b582-f5cd-4a3e-a8e0-0b2161569bef";
    private static final String ORDER_REQUEST = """
            {"checkoutId":"%s","items":[{"productId":"product-1","quantity":2,"reviewedUnitPrice":12.55}],
             "deliveryAddress":"12 Example Street"}
            """.formatted(CHECKOUT_ID);

    private final CartRepository carts = mock(CartRepository.class);
    private final CartProductClient products = mock(CartProductClient.class);
    private final OrderRepository orders = mock(OrderRepository.class);
    private final OrderStatusService orderStatuses = mock(OrderStatusService.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(
            new OrderController(new OrderService(orders,
                    new CheckoutValidator(new CartHelper(products), products, carts), carts,
                    products), orderStatuses))
            .setControllerAdvice(new GlobalExceptionHandler()).build();

    @Test
    void returnsCancelledOrderStatusInTheConflictResponse() throws Exception {
        String orderId = "507f1f77bcf86cd799439011";
        var request = new UpdateStatusRequest(orderId, OrderStatus.CANCELLED);
        var conflict = new ResponseStatusException(HttpStatus.CONFLICT, "This order has already been cancelled.");
        conflict.getBody().setProperty("orderStatus", "CANCELLED");
        when(orderStatuses.changeStatus("seller-1", "SELLER", request)).thenThrow(conflict);

        mvc.perform(patch("/orders/status").header("X-User-Id", "seller-1").header("X-User-Role", "SELLER")
                .contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"orderId":"%s","status":"CANCELLED"}
                        """.formatted(orderId)))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("This order has already been cancelled."))
                .andExpect(jsonPath("$.details.orderStatus").value("CANCELLED"));
    }

    @BeforeEach
    void returnInsertedOrders() {
        when(orders.insert(anyList())).thenAnswer(invocation -> invocation.getArgument(0));
    }

    @Test
    void groupsProductsBySellerAndSavesOneInProcessOrderPerSeller() throws Exception {
        setCart(new CartItem("product-1", 2), new CartItem("mouse", 1), new CartItem("cable", 1),
                new CartItem("unselected", 1));
        var mouse = new ProductDetails("mouse", "Mouse", BigDecimal.valueOf(4), 3, List.of(), "seller-2",
                "mouse");
        var ids = List.of("product-1", "mouse", "cable");
        when(products.findAll(ids)).thenReturn(Map.of(
                "product-1", new ProductDetails("product-1", "Keyboard", new BigDecimal("12.55"), 4,
                        List.of(), "seller-1", "keyboards"),
                "mouse", mouse,
                "cable", new ProductDetails("cable", "Cable", BigDecimal.valueOf(3), 4,
                        List.of(), "seller-1", "accessories")));
        var saved = new ArrayList<Order>();
        when(orders.insert(anyList())).thenAnswer(invocation -> {
            List<Order> batch = invocation.getArgument(0);
            saved.addAll(batch);
            return batch;
        });
        String request = ORDER_REQUEST.replace("}],", """
                },{"productId":"mouse","quantity":1,"reviewedUnitPrice":4},
                  {"productId":"cable","quantity":1,"reviewedUnitPrice":3}],
                """);

        mvc.perform(post("/orders/checkout").header("X-User-Id", "buyer-1").header("X-User-Role", "CLIENT")
                .contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.items.length()").value(3))
                .andExpect(jsonPath("$.totalAmount").value(32.10));

        assertThat(saved).hasSize(2).allSatisfy(order -> {
            assertThat(order.getStatus()).isEqualTo(OrderStatus.IN_PROCESS);
            assertThat(order.getCheckoutId()).isEqualTo(CHECKOUT_ID);
            assertThat(order.getDeliveryAddress()).isEqualTo("12 Example Street");
        });
        assertThat(saved.getFirst().getItems()).extracting(OrderItem::getProductId).containsExactly("product-1",
                "cable");
        assertThat(saved.getLast().getItems()).extracting(OrderItem::getProductId).containsExactly("mouse");
        verify(products).findAll(ids);
        verify(products).deductStock(List.of(new CartItem("product-1", 2),
                new CartItem("mouse", 1), new CartItem("cable", 1)));
    }

    @Test
    void leavesCartAndDeductionsUntouchedWhenTheSaveOutcomeIsUnknown() throws Exception {
        setCart(new CartItem("product-1", 2));
        setProduct("12.55", 2);
        when(orders.insert(anyList()))
                .thenThrow(new DataAccessResourceFailureException("Order storage unavailable"));

        mvc.perform(post("/orders/checkout").header("X-User-Id", "buyer-1").header("X-User-Role", "CLIENT")
                .contentType(MediaType.APPLICATION_JSON).content(ORDER_REQUEST))
                .andExpect(status().isServiceUnavailable());
        verify(carts, never()).removePurchasedItems(eq("buyer-1"), anyList(), any(Instant.class));
        verify(orders, never()).deleteAllById(any());
        verify(products, never()).restoreStock(anyList());
    }

    @Test
    void cleansUpOrdersBeforeRestoringStockWhenMongoRejectsTheWrite() throws Exception {
        var keyboard = new CartItem("product-1", 2);
        var mouse = new CartItem("mouse", 1);
        setCart(keyboard, mouse);
        when(products.findAll(List.of("product-1", "mouse"))).thenReturn(Map.of(
                "product-1", new ProductDetails("product-1", "Keyboard", new BigDecimal("12.55"), 2,
                        List.of(), "seller-1", null),
                "mouse", new ProductDetails("mouse", "Mouse", new BigDecimal("4.00"), 1,
                        List.of(), "seller-2", null)));
        var rejection = new MongoBulkWriteException(
                BulkWriteResult.acknowledged(1, 0, 0, 0, List.of(), List.of()),
                List.of(new BulkWriteError(11000, "Duplicate order", new BsonDocument(), 1)),
                null, new ServerAddress(), Set.of());
        var submittedOrders = new ArrayList<Order>();
        when(orders.insert(anyList())).thenAnswer(invocation -> {
            List<Order> batch = invocation.getArgument(0);
            submittedOrders.addAll(batch);
            throw new DataIntegrityViolationException("Order batch rejected", rejection);
        });

        String request = ORDER_REQUEST.replace("}],", """
                },{"productId":"mouse","quantity":1,"reviewedUnitPrice":4}],
                """);
        mvc.perform(post("/orders/checkout").header("X-User-Id", "buyer-1").header("X-User-Role", "CLIENT")
                .contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isServiceUnavailable());

        var rollback = inOrder(orders, products);
        rollback.verify(orders).deleteAllById(submittedOrders.stream().map(Order::getId).toList());
        rollback.verify(products).restoreStock(List.of(keyboard, mouse));
        verify(carts, never()).removePurchasedItems(eq("buyer-1"), anyList(), any(Instant.class));
    }

    @Test
    void returnsOnlyTheMessageWhenProductServiceRejectsTheStockBatch() throws Exception {
        setCart(new CartItem("product-1", 2), new CartItem("mouse", 1));
        when(products.findAll(List.of("product-1", "mouse"))).thenReturn(Map.of(
                "product-1", new ProductDetails("product-1", "Keyboard", new BigDecimal("12.55"), 2,
                        List.of(), "seller-1", null),
                "mouse", new ProductDetails("mouse", "Mouse", new BigDecimal("4.00"), 1,
                        List.of(), "seller-2", null)));
        String message = "Mouse — This product is out of stock.";
        doThrow(new ResponseStatusException(HttpStatus.CONFLICT, message)).when(products)
                .deductStock(List.of(new CartItem("product-1", 2), new CartItem("mouse", 1)));
        String request = ORDER_REQUEST.replace("}],", """
                },{"productId":"mouse","quantity":1,"reviewedUnitPrice":4}],
                """);

        mvc.perform(post("/orders/checkout").header("X-User-Id", "buyer-1").header("X-User-Role", "CLIENT")
                .contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value(message))
                .andExpect(jsonPath("$.details").doesNotExist());
        verify(products, never()).restoreStock(anyList());
        verify(orders, never()).insert(anyList());
        verify(carts, never()).removePurchasedItems(eq("buyer-1"), anyList(), any(Instant.class));
    }

    @Test
    void returnsSavedOrderDataBeforeCheckingTheCart() throws Exception {
        Order saved = savedOrder();
        when(orders.findByBuyerIdAndCheckoutIdOrderByIdAsc("buyer-1", CHECKOUT_ID)).thenReturn(List.of(saved));

        mvc.perform(post("/orders/checkout").header("X-User-Id", "buyer-1").header("X-User-Role", "CLIENT")
                .contentType(MediaType.APPLICATION_JSON).content(ORDER_REQUEST))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.items[0].productName").value("Saved keyboard"))
                .andExpect(jsonPath("$.items[0].unitPrice").value(10.50))
                .andExpect(jsonPath("$.totalAmount").value(21.00))
                .andExpect(jsonPath("$.deliveryAddress").value("34 Saved Street"));
        verifyNoInteractions(carts, products);
    }

    @Test
    void rejectsInvalidCheckoutIdsBeforeLookingUpOrders() throws Exception {
        mvc.perform(post("/orders/checkout").header("X-User-Id", "buyer-1").header("X-User-Role", "CLIENT")
                .contentType(MediaType.APPLICATION_JSON)
                .content(ORDER_REQUEST.replace(CHECKOUT_ID, "invalid")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.checkoutId").isString());
        verifyNoInteractions(orders);
    }

    @Test
    void returnsVerifiedDetailsForSelectedItemsOnly() throws Exception {
        var purchased = new CartItem("product-1", 2, "verified-revision");
        setCart(new CartItem("unselected", 1), purchased);
        setProduct("12.546", 2);
        mvc.perform(post("/orders/checkout").header("X-User-Id", "buyer-1").header("X-User-Role", "CLIENT")
                .contentType(MediaType.APPLICATION_JSON).content(ORDER_REQUEST))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].productName").value("Keyboard"))
                .andExpect(jsonPath("$.items[0].unitPrice").value(12.55))
                .andExpect(jsonPath("$.totalAmount").value(25.10))
                .andExpect(jsonPath("$.orders[0].orderId").isString())
                .andExpect(jsonPath("$.orders[0].status").value("IN_PROCESS"))
                .andExpect(jsonPath("$.orders[0].totalAmount").value(25.10))
                .andExpect(jsonPath("$.orders[0].deliveryAddress").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.orders[0].timeline").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.deliveryAddress").value("12 Example Street"));
        var persistence = inOrder(products, orders, carts);
        persistence.verify(products).deductStock(List.of(purchased));
        persistence.verify(orders).insert(anyList());
        persistence.verify(carts).removePurchasedItems(eq("buyer-1"), eq(List.of(purchased)),
                any(Instant.class));
    }

    @Test
    void confirmsSavedOrdersEvenWhenCartCleanupFails() throws Exception {
        setCart(new CartItem("product-1", 2));
        setProduct("12.55", 2);
        doThrow(new DataAccessResourceFailureException("Cart unavailable")).when(carts)
                .removePurchasedItems(eq("buyer-1"), anyList(), any(Instant.class));

        mvc.perform(post("/orders/checkout").header("X-User-Id", "buyer-1").header("X-User-Role", "CLIENT")
                .contentType(MediaType.APPLICATION_JSON).content(ORDER_REQUEST))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.orders.length()").value(1))
                .andExpect(jsonPath("$.cartCleanupFailed").value(true));
    }

    @Test
    void listsSellerOrdersSeparatelyForTheBuyerAndScopesTheSellerList() throws Exception {
        Order saved = savedOrder();
        var otherSeller = new Order("buyer-1", CHECKOUT_ID, List.of(
                new OrderItem("mouse", "seller-2", "Mouse", null, 1, new BigDecimal("5.00"))),
                "34 Saved Street", Instant.EPOCH);
        var pageable = PageRequest.of(0, 20, Sort.by(Sort.Direction.DESC, "createdAt", "id"));
        when(orders.findOrdersByFilters(new Document("buyerId", "buyer-1").append("hiddenFromBuyer", new Document("$ne", true)), pageable))
                .thenReturn(new PageImpl<>(List.of(saved, otherSeller), pageable, 2));
        when(orders.findOrdersByFilters(new Document("buyerId", "buyer-2").append("hiddenFromBuyer", new Document("$ne", true)), pageable)).thenReturn(Page.empty(pageable));
        when(orders.findOrdersByFilters(sellerFilters("seller-1"), pageable))
                .thenReturn(new PageImpl<>(List.of(saved), pageable, 1));

        mvc.perform(get("/orders")
                .header("X-User-Id", "buyer-1").header("X-User-Role", "CLIENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].orderId").value(saved.getId().toHexString()))
                .andExpect(jsonPath("$.content[0].sellerId").value("seller-1"))
                .andExpect(jsonPath("$.content[0].items[0].productName").value("Saved keyboard"))
                .andExpect(jsonPath("$.content[0].totalAmount").value(21.00))
                .andExpect(jsonPath("$.content[0].deliveryAddress").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.content[0].timeline").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.content[1].orderId").value(otherSeller.getId().toHexString()))
                .andExpect(jsonPath("$.page.size").value(20))
                .andExpect(jsonPath("$.page.totalElements").value(2));
        mvc.perform(get("/orders")
                .header("X-User-Id", "buyer-2").header("X-User-Role", "CLIENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").isEmpty());
        mvc.perform(get("/orders")
                .header("X-User-Id", "seller-1").header("X-User-Role", "SELLER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content.length()").value(1))
                .andExpect(jsonPath("$.content[0].sellerId").value("seller-1"));
        mvc.perform(get("/orders")
                .header("X-User-Id", "other-user").header("X-User-Role", "OTHER"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(carts, products);
    }

    @Test
    void passesTheStatusAndCreationDateRangeToTheSellerQuery() throws Exception {
        var from = Instant.parse("2026-12-20T23:00:00Z");
        var before = Instant.parse("2026-12-22T23:00:00Z");
        var pageable = PageRequest.of(1, 20, Sort.by(Sort.Direction.DESC, "createdAt", "id"));
        var filters = sellerFilters("seller-1").append("status", "SHIPPED")
                .append("createdAt", new Document("$gte", Date.from(from)).append("$lt", Date.from(before)));
        when(orders.findOrdersByFilters(filters, pageable)).thenReturn(Page.empty(pageable));

        mvc.perform(get("/orders").header("X-User-Id", "seller-1").header("X-User-Role", "SELLER")
                .param("page", "1").param("status", "SHIPPED")
                .param("createdFrom", from.toString()).param("createdBefore", before.toString()))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.page.number").value(1));
    }

    @Test
    void rejectsAReversedCreationDateRange() throws Exception {
        mvc.perform(get("/orders").header("X-User-Id", "buyer-1").header("X-User-Role", "CLIENT")
                .param("createdFrom", "2026-12-22T00:00:00Z")
                .param("createdBefore", "2026-12-21T00:00:00Z"))
                .andExpect(status().isBadRequest());
        verify(orders, never()).findOrdersByFilters(any(), any());
    }

    @Test
    void redoesACompletedOrderIntoTheCurrentCartWithOneWrite() throws Exception {
        Order order = savedOrder();
        ReflectionTestUtils.setField(order, "status", OrderStatus.CANCELLED);
        var unrelated = new CartItem("unrelated", 1, "keep-this-revision");
        var cart = new Cart(null, "buyer-1", List.of(
                new CartItem("product-1", 1, "previous-revision"), unrelated), null, null);
        when(orders.findByIdAndBuyerId(order.getId(), "buyer-1")).thenReturn(Optional.of(order));
        when(carts.find("buyer-1")).thenReturn(cart);
        when(products.findAll(List.of("product-1"))).thenReturn(Map.of("product-1",
                new ProductDetails("product-1", "Keyboard", BigDecimal.valueOf(20), 3,
                        List.of(), "seller-1", null)));
        when(carts.saveRedoItems(eq("buyer-1"), eq(cart), anyList(), any(Instant.class))).thenAnswer(invocation -> {
            List<CartItem> items = invocation.getArgument(2);
            assertThat(items).hasSize(2).contains(unrelated);
            assertThat(items.getFirst().getQuantity()).isEqualTo(3);
            assertThat(items.getFirst().getRevision()).isNotBlank().isNotEqualTo("previous-revision");
            return true;
        });

        mvc.perform(post("/orders/{orderId}/redo", order.getId().toHexString())
                .header("X-User-Id", "buyer-1").header("X-User-Role", "CLIENT"))
                .andExpect(status().isNoContent());

        verify(products).findAll(List.of("product-1"));
        verify(products, never()).deductStock(anyList());
        verify(carts).saveRedoItems(eq("buyer-1"), eq(cart), anyList(), any(Instant.class));
    }

    @Test
    void reportsDeletedAndUnavailableItemsWithoutWritingTheCart() throws Exception {
        var order = new Order("buyer-1", CHECKOUT_ID, List.of(
                new OrderItem("product-1", "seller-1", "Keyboard", null, 2, BigDecimal.TEN),
                new OrderItem("deleted", "seller-1", "Mouse", null, 1, BigDecimal.ONE),
                new OrderItem("empty", "seller-1", "Cable", null, 1, BigDecimal.ONE)),
                "12 Example Street", Instant.EPOCH);
        ReflectionTestUtils.setField(order, "status", OrderStatus.DELIVERED);
        when(orders.findByIdAndBuyerId(order.getId(), "buyer-1")).thenReturn(Optional.of(order));
        setCart(new CartItem("product-1", 1));
        when(products.findAll(List.of("product-1", "deleted", "empty"))).thenReturn(Map.of(
                "product-1", new ProductDetails("product-1", "Keyboard", BigDecimal.TEN, 2,
                        List.of(), "seller-1", null),
                "empty", new ProductDetails("empty", "Cable", BigDecimal.ONE, 0,
                        List.of(), "seller-1", null)));

        mvc.perform(post("/orders/{orderId}/redo", order.getId().toHexString())
                .header("X-User-Id", "buyer-1").header("X-User-Role", "CLIENT"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.details.items.length()").value(3))
                .andExpect(jsonPath("$.details.items[0].productName").value("Keyboard"))
                .andExpect(jsonPath("$.details.items[0].message")
                        .value("Only 2 in stock. You need 3 including the items already in your cart."))
                .andExpect(jsonPath("$.details.items[1].productName").value("Mouse"))
                .andExpect(jsonPath("$.details.items[1].message").value("This product is no longer available."))
                .andExpect(jsonPath("$.details.items[2].productName").value("Cable"))
                .andExpect(jsonPath("$.details.items[2].message").value("This product is out of stock."));

        verify(carts, never()).saveRedoItems(any(), any(), anyList(), any(Instant.class));
    }

    @Test
    void reportsWhenAnotherRequestCreatesTheCartBeforeSavingRedo() throws Exception {
        Order order = savedOrder();
        ReflectionTestUtils.setField(order, "status", OrderStatus.DELIVERED);
        when(orders.findByIdAndBuyerId(order.getId(), "buyer-1")).thenReturn(Optional.of(order));
        when(products.findAll(List.of("product-1"))).thenReturn(Map.of("product-1",
                new ProductDetails("product-1", "Keyboard", BigDecimal.TEN, 2,
                        List.of(), "seller-1", null)));
        when(carts.saveRedoItems(eq("buyer-1"), isNull(), anyList(), any(Instant.class))).thenReturn(false);

        mvc.perform(post("/orders/{orderId}/redo", order.getId().toHexString())
                .header("X-User-Id", "buyer-1").header("X-User-Role", "CLIENT"))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message")
                        .value("Your cart changed while adding these items. Try Redo order again."));

        verify(carts).saveRedoItems(eq("buyer-1"), isNull(), anyList(), any(Instant.class));
        verify(products, never()).deductStock(anyList());
    }

    @Test
    void rejectsRedoForHiddenOrdersAndInvalidIds() throws Exception {
        Order order = savedOrder();
        ReflectionTestUtils.setField(order, "status", OrderStatus.DELIVERED);
        ReflectionTestUtils.setField(order, "hiddenFromBuyer", true);
        when(orders.findByIdAndBuyerId(order.getId(), "buyer-1")).thenReturn(Optional.of(order));

        mvc.perform(post("/orders/{orderId}/redo", order.getId().toHexString())
                .header("X-User-Id", "buyer-1").header("X-User-Role", "CLIENT"))
                .andExpect(status().isNotFound());
        mvc.perform(post("/orders/{orderId}/redo", "invalid-id")
                .header("X-User-Id", "buyer-1").header("X-User-Role", "CLIENT"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(products, carts);
    }

    @Test
    void rejectsRedoForAnActiveOrderOrAnotherAccount() throws Exception {
        Order order = savedOrder();
        when(orders.findByIdAndBuyerId(order.getId(), "buyer-1")).thenReturn(Optional.of(order));
        when(orders.findByIdAndBuyerId(order.getId(), "buyer-2")).thenReturn(Optional.empty());

        mvc.perform(post("/orders/{orderId}/redo", order.getId().toHexString())
                .header("X-User-Id", "buyer-1").header("X-User-Role", "CLIENT")).andExpect(status().isConflict());
        mvc.perform(post("/orders/{orderId}/redo", order.getId().toHexString())
                .header("X-User-Id", "buyer-2").header("X-User-Role", "CLIENT")).andExpect(status().isNotFound());
        mvc.perform(post("/orders/{orderId}/redo", order.getId().toHexString())
                .header("X-User-Id", "seller-1").header("X-User-Role", "SELLER")).andExpect(status().isForbidden());
        verifyNoInteractions(products, carts);
    }

    @Test
    void returnsBuyerAnalyticsFromDeliveredOrderSnapshotsIncludingHiddenOrders() throws Exception {
        Order newest = new Order("buyer-1", CHECKOUT_ID, List.of(
                new OrderItem("keyboard", "seller-1", "Keyboard", "keyboards", 2, BigDecimal.TEN),
                new OrderItem("monitor", "seller-1", "Monitor", null, 1, new BigDecimal("100.00"))),
                "34 Saved Street", Instant.EPOCH.plusSeconds(100));
        Order hidden = new Order("buyer-1", CHECKOUT_ID, List.of(
                new OrderItem("keyboard", "seller-1", "Old keyboard name", "keyboards", 3, new BigDecimal("5.00"))),
                "34 Saved Street", Instant.EPOCH);
        ReflectionTestUtils.setField(newest, "status", OrderStatus.DELIVERED);
        ReflectionTestUtils.setField(hidden, "status", OrderStatus.DELIVERED);
        ReflectionTestUtils.setField(hidden, "hiddenFromBuyer", true);
        when(orders.findByBuyerIdAndStatusOrderByCreatedAtDescIdDesc("buyer-1", OrderStatus.DELIVERED))
                .thenReturn(List.of(newest, hidden));

        mvc.perform(get("/orders/analytics").header("X-User-Id", "buyer-1").header("X-User-Role", "CLIENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deliveredOrderCount").value(2))
                .andExpect(jsonPath("$.totalSpent").value(135.00))
                .andExpect(jsonPath("$.topProducts[0].productId").value("keyboard"))
                .andExpect(jsonPath("$.topProducts[0].productName").value("Keyboard"))
                .andExpect(jsonPath("$.topProducts[0].unitsPurchased").value(5))
                .andExpect(jsonPath("$.topProducts[0].totalSpent").value(35.00))
                .andExpect(jsonPath("$.topProducts[1].productId").value("monitor"))
                .andExpect(jsonPath("$.topCategories[0].category").value("keyboards"))
                .andExpect(jsonPath("$.topCategories[0].unitsPurchased").value(5))
                .andExpect(jsonPath("$.topCategories[1].category").value("uncategorized"));
        verifyNoInteractions(products, carts);
    }

    @Test
    void calculatesSellerRevenueAndRanksOnlyTheirDeliveredItemsByUnitsSold() throws Exception {
        Order newest = new Order("buyer-1", CHECKOUT_ID, List.of(
                new OrderItem("keyboard", "seller-1", "Keyboard", "keyboards", 2, BigDecimal.TEN),
                new OrderItem("monitor", "seller-1", "Monitor", "monitors", 1, new BigDecimal("100.00")),
                new OrderItem("cable", "seller-2", "Cable", "accessories", 9, BigDecimal.TEN)),
                "34 Saved Street", Instant.EPOCH.plusSeconds(100));
        Order hidden = new Order("buyer-2", CHECKOUT_ID, List.of(
                new OrderItem("keyboard", "seller-1", "Old keyboard name", "keyboards", 3, new BigDecimal("5.00"))),
                "34 Saved Street", Instant.EPOCH);
        ReflectionTestUtils.setField(newest, "status", OrderStatus.DELIVERED);
        ReflectionTestUtils.setField(hidden, "status", OrderStatus.DELIVERED);
        ReflectionTestUtils.setField(hidden, "hiddenFromBuyer", true);
        when(orders.findByItemsSellerIdAndStatusOrderByCreatedAtDescIdDesc("seller-1", OrderStatus.DELIVERED))
                .thenReturn(List.of(newest, hidden));

        mvc.perform(get("/orders/analytics").header("X-User-Id", "seller-1").header("X-User-Role", "SELLER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deliveredOrderCount").value(2))
                .andExpect(jsonPath("$.revenue").value(135.00))
                .andExpect(jsonPath("$.unitsSold").value(6))
                .andExpect(jsonPath("$.bestSellingProducts.length()").value(2))
                .andExpect(jsonPath("$.bestSellingProducts[0].productId").value("keyboard"))
                .andExpect(jsonPath("$.bestSellingProducts[0].productName").value("Keyboard"))
                .andExpect(jsonPath("$.bestSellingProducts[0].unitsSold").value(5))
                .andExpect(jsonPath("$.bestSellingProducts[0].revenue").value(35.00))
                .andExpect(jsonPath("$.bestSellingProducts[1].productId").value("monitor"))
                .andExpect(jsonPath("$.totalSpent").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.topCategories").doesNotHaveJsonPath());
        verifyNoInteractions(products, carts);
    }

    @Test
    void returnsEmptyRankingsForAccountsWithoutDeliveredOrders() throws Exception {
        mvc.perform(get("/orders/analytics").header("X-User-Id", "seller-1").header("X-User-Role", "SELLER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deliveredOrderCount").value(0))
                .andExpect(jsonPath("$.revenue").value(0))
                .andExpect(jsonPath("$.unitsSold").value(0))
                .andExpect(jsonPath("$.bestSellingProducts").isEmpty());
        mvc.perform(get("/orders/analytics").header("X-User-Id", "buyer-2").header("X-User-Role", "CLIENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.deliveredOrderCount").value(0))
                .andExpect(jsonPath("$.totalSpent").value(0))
                .andExpect(jsonPath("$.topProducts").isEmpty())
                .andExpect(jsonPath("$.topCategories").isEmpty());
    }

    @Test
    void rejectsUnsupportedRolesForOrderAnalytics() throws Exception {
        mvc.perform(get("/orders/analytics").header("X-User-Id", "account-1").header("X-User-Role", "OTHER"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(orders);
    }

    @Test
    void returnsSavedOrderDetailsAndChronologicalTimeline() throws Exception {
        Order order = savedOrder();
        ReflectionTestUtils.setField(order, "status", OrderStatus.DELIVERED);
        ReflectionTestUtils.setField(order, "statusHistory", List.of(
                new OrderStatusEvent(OrderStatus.DELIVERED, Instant.EPOCH.plusSeconds(200)),
                new OrderStatusEvent(OrderStatus.SHIPPED, Instant.EPOCH.plusSeconds(100))));
        when(orders.findByIdAndBuyerId(order.getId(), "buyer-1")).thenReturn(Optional.of(order));

        mvc.perform(get("/orders/{orderId}", order.getId().toHexString())
                .header("X-User-Id", "buyer-1").header("X-User-Role", "CLIENT"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DELIVERED"))
                .andExpect(jsonPath("$.deliveryAddress").value("34 Saved Street"))
                .andExpect(jsonPath("$.items[0].productName").value("Saved keyboard"))
                .andExpect(jsonPath("$.items[0].quantityTotalPrice").value(21.0))
                .andExpect(jsonPath("$.totalAmount").value(21.0))
                .andExpect(jsonPath("$.timeline.length()").value(2))
                .andExpect(jsonPath("$.timeline[0].status").value("SHIPPED"))
                .andExpect(jsonPath("$.timeline[0].changedAt").isNotEmpty())
                .andExpect(jsonPath("$.timeline[0].actorRole").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.timeline[0].actorId").doesNotHaveJsonPath())
                .andExpect(jsonPath("$.timeline[1].status").value("DELIVERED"));

        verifyNoInteractions(products, carts);
    }

    @Test
    void protectsOrderDetailsAndLetsTheSellerViewAnOrderHiddenByTheBuyer() throws Exception {
        Order order = savedOrder();
        ReflectionTestUtils.setField(order, "hiddenFromBuyer", true);
        ReflectionTestUtils.setField(order, "statusHistory", null);
        when(orders.findByIdAndBuyerId(order.getId(), "buyer-1")).thenReturn(Optional.of(order));
        when(orders.findById(order.getId())).thenReturn(Optional.of(order));
        String id = order.getId().toHexString();

        mvc.perform(get("/orders/{orderId}", id)
                .header("X-User-Id", "buyer-1").header("X-User-Role", "CLIENT")).andExpect(status().isNotFound());
        mvc.perform(get("/orders/{orderId}", id)
                .header("X-User-Id", "buyer-2").header("X-User-Role", "CLIENT")).andExpect(status().isNotFound());
        mvc.perform(get("/orders/{orderId}", id)
                .header("X-User-Id", "seller-2").header("X-User-Role", "SELLER")).andExpect(status().isNotFound());
        mvc.perform(get("/orders/{orderId}", id)
                .header("X-User-Id", "seller-1").header("X-User-Role", "SELLER"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.timeline").isEmpty());
        mvc.perform(get("/orders/{orderId}", "invalid-id")
                .header("X-User-Id", "seller-1").header("X-User-Role", "SELLER")).andExpect(status().isBadRequest());
    }

    private Document sellerFilters(String sellerId) {
        return new Document("items.sellerId", sellerId).append("items",
                new Document("$not", new Document("$elemMatch",
                        new Document("sellerId", new Document("$ne", sellerId)))));
    }

    @ParameterizedTest
    @EnumSource(value = OrderStatus.class, names = { "DELIVERED", "CANCELLED" })
    void hidesAFinishedOrderFromItsBuyersHistory(OrderStatus status) throws Exception {
        Order order = savedOrder();
        ReflectionTestUtils.setField(order, "status", status);
        when(orders.findByIdAndBuyerId(order.getId(), "buyer-1")).thenReturn(Optional.of(order));

        mvc.perform(delete("/orders/{orderId}", order.getId().toHexString())
                .header("X-User-Id", "buyer-1").header("X-User-Role", "CLIENT"))
                .andExpect(status().isNoContent());

        verify(orders).hideFromBuyerHistory(order.getId(), "buyer-1", status);
        verifyNoInteractions(products, carts);
    }

    @Test
    void rejectsRemovingActiveOrdersAndOrdersOwnedByAnotherBuyer() throws Exception {
        Order order = savedOrder();
        when(orders.findByIdAndBuyerId(order.getId(), "buyer-1")).thenReturn(Optional.of(order));
        when(orders.findByIdAndBuyerId(order.getId(), "buyer-2")).thenReturn(Optional.empty());

        mvc.perform(delete("/orders/{orderId}", order.getId().toHexString())
                .header("X-User-Id", "buyer-1").header("X-User-Role", "CLIENT"))
                .andExpect(status().isConflict());
        mvc.perform(delete("/orders/{orderId}", order.getId().toHexString())
                .header("X-User-Id", "buyer-2").header("X-User-Role", "CLIENT"))
                .andExpect(status().isNotFound());
        mvc.perform(delete("/orders/{orderId}", order.getId().toHexString())
                .header("X-User-Id", "seller-1").header("X-User-Role", "SELLER"))
                .andExpect(status().isForbidden());
        verify(orders, never()).hideFromBuyerHistory(any(), any(), any());
    }

    @Test
    void rejectsSellers() throws Exception {
        mvc.perform(post("/orders/checkout").header("X-User-Id", "seller-1").header("X-User-Role", "SELLER")
                .contentType(MediaType.APPLICATION_JSON).content(ORDER_REQUEST))
                .andExpect(status().isForbidden());
    }

    @Test
    void validatesAddressAndSelectedItems() throws Exception {
        String invalidRequest = ORDER_REQUEST.replace("12 Example Street", "  ")
                .replace("\"quantity\":2", "\"quantity\":1.5")
                .replace("\"reviewedUnitPrice\":12.55", "\"reviewedUnitPrice\":0");
        mvc.perform(post("/orders/checkout").header("X-User-Id", "buyer-1").header("X-User-Role", "CLIENT")
                .contentType(MediaType.APPLICATION_JSON).content(invalidRequest))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.deliveryAddress").isString())
                .andExpect(jsonPath("$.details['items[0].quantity']").isString())
                .andExpect(jsonPath("$.details['items[0].reviewedUnitPrice']").isString());
    }

    @Test
    void rejectsAddressesThatAreTooShortAfterTrimming() throws Exception {
        String request = ORDER_REQUEST.replace("12 Example Street", "   12 Main St   ");
        mvc.perform(post("/orders/checkout").header("X-User-Id", "buyer-1").header("X-User-Role", "CLIENT")
                .contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.deliveryAddress").isString());
    }

    @Test
    void reportsCartStockAndPriceIssuesTogether() throws Exception {
        setCart(new CartItem("product-1", 1), new CartItem("valid", 1));
        when(products.findAll(List.of("product-1", "valid"))).thenReturn(Map.of(
                "product-1", new ProductDetails("product-1", "Keyboard", new BigDecimal("15.00"), 0,
                        List.of(), "seller-1", null),
                "valid", new ProductDetails("valid", "Mouse", BigDecimal.valueOf(5), 2,
                        List.of(), "seller-2", null)));
        String request = ORDER_REQUEST.replace("}],", """
                },{"productId":"removed","quantity":1,"reviewedUnitPrice":5},
                  {"productId":"valid","quantity":1,"reviewedUnitPrice":5}],
                """);
        mvc.perform(post("/orders/checkout").header("X-User-Id", "buyer-1").header("X-User-Role", "CLIENT")
                .contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.details.items.length()").value(4))
                .andExpect(jsonPath("$.details.items[0].message")
                        .value("Cart quantity changed from 2 to 1."))
                .andExpect(jsonPath("$.details.items[1].productId").value("removed"))
                .andExpect(jsonPath("$.details.items[1].message")
                        .value("This item was removed from your cart."))
                .andExpect(jsonPath("$.details.items[2].productId").value("product-1"))
                .andExpect(jsonPath("$.details.items[2].message")
                        .value("This product is out of stock."))
                .andExpect(jsonPath("$.details.items[3].productId").value("product-1"))
                .andExpect(jsonPath("$.details.items[3].message").value("The unit price changed."))
                .andExpect(jsonPath("$.details.items[3].currentUnitPrice").value(15));
        verify(orders, never()).insert(anyList());
    }

    @Test
    void reportsDeletedOutOfStockAndInsufficientStockItems() throws Exception {
        setCart(new CartItem("product-1", 2), new CartItem("empty", 1), new CartItem("low", 2));
        String request = """
                {"checkoutId":"%s","items":[{"productId":"product-1","quantity":2,"reviewedUnitPrice":12.55},
                          {"productId":"empty","quantity":1,"reviewedUnitPrice":5},
                          {"productId":"low","quantity":2,"reviewedUnitPrice":5}],
                 "deliveryAddress":"12 Example Street"}
                """
                .formatted(CHECKOUT_ID);
        when(products.findAll(List.of("product-1", "empty", "low"))).thenReturn(Map.of(
                "empty",
                new ProductDetails("empty", "Empty", BigDecimal.valueOf(5), 0, List.of(), "seller-1",
                        null),
                "low", new ProductDetails("low", "Low", BigDecimal.valueOf(5), 1, List.of(), "seller-1",
                        null)));
        mvc.perform(post("/orders/checkout").header("X-User-Id", "buyer-1").header("X-User-Role", "CLIENT")
                .contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.details.items[0].message")
                        .value("This product was removed from the catalog."))
                .andExpect(jsonPath("$.details.items[1].message")
                        .value("This product is out of stock."))
                .andExpect(jsonPath("$.details.items[2].message").value("Only 1 in stock."));
    }

    @Test
    void reportsCurrentPriceAndAcceptsReconfirmedPrice() throws Exception {
        setCart(new CartItem("product-1", 2));
        setProduct("15.00", 2);
        mvc.perform(post("/orders/checkout").header("X-User-Id", "buyer-1").header("X-User-Role", "CLIENT")
                .contentType(MediaType.APPLICATION_JSON).content(ORDER_REQUEST))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.details.items[0].currentUnitPrice").value(15));
        mvc.perform(post("/orders/checkout").header("X-User-Id", "buyer-1").header("X-User-Role", "CLIENT")
                .contentType(MediaType.APPLICATION_JSON).content(ORDER_REQUEST.replace("12.55", "15")))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.totalAmount").value(30));
    }

    private void setCart(CartItem... items) {
        when(carts.find("buyer-1")).thenReturn(new Cart(null, "buyer-1", List.of(items), null, null));
    }

    private Order savedOrder() {
        return new Order("buyer-1", CHECKOUT_ID, List.of(
                new OrderItem("product-1", "seller-1", "Saved keyboard", null, 2,
                        new BigDecimal("10.50"))),
                "34 Saved Street", Instant.EPOCH);
    }

    private void setProduct(String price, int stock) {
        when(products.findAll(List.of("product-1"))).thenReturn(Map.of("product-1",
                new ProductDetails("product-1", "Keyboard", new BigDecimal(price), stock, List.of(),
                        "seller-1", null)));
    }
}
