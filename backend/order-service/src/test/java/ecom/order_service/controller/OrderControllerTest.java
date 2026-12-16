package ecom.order_service.controller;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doAnswer;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.HashMap;
import java.util.Map;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicReference;
import java.util.stream.Collectors;

import org.bson.types.ObjectId;
import org.mockito.ArgumentCaptor;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.MediaType;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import ecom.order_service.exception.GlobalExceptionHandler;
import ecom.order_service.helpers.CartHelper;
import ecom.order_service.helpers.CheckoutReviewUtil;
import ecom.order_service.model.Cart;
import ecom.order_service.model.CartItem;
import ecom.order_service.model.Order;
import ecom.order_service.model.OrderItem;
import ecom.order_service.model.OrderStatus;
import ecom.order_service.model.OrderStatusChange;
import ecom.order_service.repository.CartRepository;
import ecom.order_service.repository.OrderRepository;
import ecom.order_service.service.CartProductClient;
import ecom.order_service.dto.response.ProductDetails;
import ecom.order_service.service.CheckoutService;
import ecom.order_service.service.CheckoutOrders;

class OrderControllerTest {

    private static final String BUYER_ID = "buyer-1";
    private static final String CHECKOUT_ID = "187d46b5-7349-46f1-aeb6-1915fdbcc669";
    private final CartRepository carts = mock(CartRepository.class);
    private final CartProductClient products = mock(CartProductClient.class);
    private final OrderRepository orders = mock(OrderRepository.class);
    private final List<Order> saved = new ArrayList<>();
    private final Map<String, ProductDetails> catalog = new HashMap<>();
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(
            new OrderController(new CheckoutService(carts, new CheckoutReviewUtil(new CartHelper(products), products),
                    new CheckoutOrders(carts, orders, products))))
            .setControllerAdvice(new GlobalExceptionHandler()).build();

    @BeforeEach
    void configureCheckoutWrites() {
        when(products.findAll(any())).thenAnswer(invocation -> {
            List<String> ids = invocation.getArgument(0);
            return ids.stream().filter(catalog::containsKey).collect(Collectors.toMap(id -> id, catalog::get));
        });
        when(carts.claim(any(), any())).thenReturn(true);
        when(carts.finish(any(), any(), any(), any())).thenReturn(true);
        when(orders.findCheckout(BUYER_ID, CHECKOUT_ID)).thenAnswer(invocation -> List.copyOf(saved));
        when(orders.saveSellerOrder(any())).thenAnswer(invocation -> {
            return saveOrder(invocation.getArgument(0));
        });
    }

    @Test
    void createsSellerOrdersAndKeepsUnselectedItems() throws Exception {
        product("keyboard", "Keyboard", "12.55", 4);
        product("mouse", "Mouse", "5.00", 4);
        cart(new CartItem("keyboard", 2), new CartItem("mouse", 1), new CartItem("unselected", 1));
        when(products.deduct(eq("keyboard"), anyString(), eq(2))).thenReturn(true);
        when(products.deduct(eq("mouse"), anyString(), eq(1))).thenReturn(true);

        mvc.perform(request("CLIENT", "42 Market Street", "30.10", """
                [{"productId":"keyboard","quantity":2,"unitPrice":12.55},{"productId":"mouse","quantity":1,"unitPrice":5.00}]
                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("SAVED"))
                .andExpect(jsonPath("$.checkoutId").value(CHECKOUT_ID))
                .andExpect(jsonPath("$.total").value(30.10))
                .andExpect(jsonPath("$.orderIds.length()").value(2));

        assertThat(saved).extracting(Order::getSellerId).containsExactlyInAnyOrder("seller-keyboard", "seller-mouse");
        assertThat(saved).allSatisfy(order -> {
            assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING);
            assertThat(order.getStatusTimeline()).containsExactly(
                    new OrderStatusChange(OrderStatus.PENDING, order.getCreatedAt(), BUYER_ID));
            assertThat(order.getDeliveryAddress()).isEqualTo("42 Market Street");
            assertThat(order.getPaymentMethod()).isEqualTo("PAY_ON_DELIVERY");
        });
        verify(carts).finish(eq(BUYER_ID), any(),
                eq(List.of(new CartItem("keyboard", 2), new CartItem("mouse", 1))), any());
    }

    @Test
    void returnsAnUpdatedQuoteAndAcceptsItOnReconfirmation() throws Exception {
        cart(new CartItem("keyboard", 2));
        product("keyboard", "Keyboard", "15.50", 3);
        when(products.deduct(eq("keyboard"), anyString(), eq(2))).thenReturn(true);

        mvc.perform(request("CLIENT", "42 Market Street", """
                [{"productId":"keyboard","quantity":2,"unitPrice":12.55}]
                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value("PRICE_CHANGED"))
                .andExpect(jsonPath("$.items[0].unitPrice").value(15.50))
                .andExpect(jsonPath("$.total").value(31.00));

        mvc.perform(request("CLIENT", "42 Market Street", "31.00", """
                [{"productId":"keyboard","quantity":2,"unitPrice":15.50}]
                """))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.status").value("SAVED"));
    }

    @Test
    void reportsItemsThatAreMissingChangedOrShortOnStock() throws Exception {
        cart(new CartItem("keyboard", 3), new CartItem("mouse", 2));
        product("keyboard", "Keyboard", "12.55", 2);
        product("mouse", "Mouse", "5.00", 3);

        mvc.perform(request("CLIENT", "42 Market Street", """
                [{"productId":"keyboard","quantity":3,"unitPrice":12.55},
                 {"productId":"mouse","quantity":1,"unitPrice":5.00},
                 {"productId":"other-buyers-item","quantity":1,"unitPrice":5.00}]
                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value("CART_CHANGED"))
                .andExpect(jsonPath("$.issues[0].message").value("Only 2 in stock."))
                .andExpect(jsonPath("$.issues[1].message").value("The quantity in your cart changed."))
                .andExpect(jsonPath("$.issues[2].productId").value("other-buyers-item"))
                .andExpect(jsonPath("$.issues[2].message").value("This item is no longer in your cart."));

        verify(products).findAll(List.of("keyboard", "mouse"));
        verifyNoMoreInteractions(products);
    }

    @Test
    void reversesStockWhenAProductSellsOutDuringCheckout() throws Exception {
        cart(new CartItem("keyboard", 2), new CartItem("mouse", 1));
        product("keyboard", "Keyboard", "12.55", 4);
        product("mouse", "Mouse", "5.00", 4);
        when(products.deduct(eq("keyboard"), anyString(), eq(2))).thenReturn(true);

        mvc.perform(request("CLIENT", "42 Market Street", "30.10", """
                [{"productId":"keyboard","quantity":2,"unitPrice":12.55},
                 {"productId":"mouse","quantity":1,"unitPrice":5.00}]
                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value("CART_CHANGED"))
                .andExpect(jsonPath("$.issues[0].productId").value("mouse"));

        var operation = ArgumentCaptor.forClass(String.class);
        verify(products).deduct(eq("keyboard"), operation.capture(), eq(2));
        verify(products).restore("keyboard", operation.getValue(), 2);
        verify(products).restore("mouse", operation.getValue(), 1);
        verify(carts).release(eq(BUYER_ID), any());
        verify(carts, never()).finish(any(), any(), any(), any());
        assertThat(saved).isEmpty();
    }

    @Test
    void reportsAnActiveSubmissionAndReplaysItsOrdersAfterCompletion() throws Exception {
        when(carts.checkoutInProgress(BUYER_ID)).thenReturn(true);
        var order = Order.pending(BUYER_ID, CHECKOUT_ID, "seller", List.of(
                new OrderItem("keyboard", "seller", "Keyboard", "electronics", 2, new BigDecimal("12.55"))),
                "42 Market Street", Instant.now());
        var orderId = new ObjectId();
        ReflectionTestUtils.setField(order, "id", orderId);
        saved.add(order);
        var request = request("CLIENT", "42 Market Street", """
                [{"productId":"keyboard","quantity":2,"unitPrice":12.55}]
                """);

        mvc.perform(request).andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("Checkout is in progress. Try confirming again shortly."));

        when(carts.checkoutInProgress(BUYER_ID)).thenReturn(false);
        mvc.perform(request).andExpect(status().isCreated())
                .andExpect(jsonPath("$.orderIds[0]").value(orderId.toHexString()))
                .andExpect(jsonPath("$.total").value(25.10));

        verifyNoInteractions(products);
        verify(carts, never()).claim(any(), any());
    }

    @Test
    void concurrentConfirmationsDeductStockOnce() throws Exception {
        var items = List.of(new CartItem("keyboard", 2));
        var now = Instant.now();
        var initial = new Cart(null, BUYER_ID, items, now, now);
        var claim = new AtomicReference<String>();
        var deducting = new CountDownLatch(1);
        var proceed = new CountDownLatch(1);
        product("keyboard", "Keyboard", "12.55", 4);
        when(carts.find(BUYER_ID)).thenReturn(initial);
        when(carts.checkoutInProgress(BUYER_ID)).thenAnswer(invocation -> claim.get() != null);
        when(carts.claim(eq(initial), anyString())).thenAnswer(invocation ->
                claim.compareAndSet(null, invocation.getArgument(1)));
        when(carts.finish(eq(BUYER_ID), anyString(), any(), any())).thenAnswer(invocation ->
                claim.compareAndSet(invocation.getArgument(1), null));
        when(products.deduct(eq("keyboard"), anyString(), eq(2))).thenAnswer(invocation -> {
            deducting.countDown();
            return proceed.await(10, TimeUnit.SECONDS);
        });

        String body = """
                [{"productId":"keyboard","quantity":2,"unitPrice":12.55}]
                """;
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            var first = executor.submit(() -> mvc.perform(request("CLIENT", "42 Market Street", body))
                    .andExpect(status().isCreated()));
            try {
                assertThat(deducting.await(10, TimeUnit.SECONDS)).isTrue();
                mvc.perform(request("CLIENT", "42 Market Street", body)).andExpect(status().isConflict())
                        .andExpect(jsonPath("$.message").value("Checkout is in progress. Try confirming again shortly."));
            } finally {
                proceed.countDown();
            }
            first.get(10, TimeUnit.SECONDS);
        }

        verify(products).deduct(eq("keyboard"), anyString(), eq(2));
        assertThat(saved).singleElement().satisfies(order ->
                assertThat(order.getStatus()).isEqualTo(OrderStatus.PENDING));
    }

    @Test
    void cleansUpPartialOrdersAndRestoresStockIfSavingFails() throws Exception {
        cart(new CartItem("keyboard", 2), new CartItem("mouse", 1));
        product("keyboard", "Keyboard", "12.55", 4);
        product("mouse", "Mouse", "5.00", 4);
        when(products.deduct(anyString(), anyString(), anyInt())).thenReturn(true);
        doAnswer(invocation -> saveOrder(invocation.getArgument(0)))
                .doThrow(new DataAccessResourceFailureException("Order database unavailable"))
                .when(orders).saveSellerOrder(any());
        doAnswer(invocation -> {
            saved.clear();
            return null;
        }).when(orders).removeCheckoutOrders(BUYER_ID, CHECKOUT_ID);

        mvc.perform(request("CLIENT", "42 Market Street", "30.10", """
                [{"productId":"keyboard","quantity":2,"unitPrice":12.55},{"productId":"mouse","quantity":1,"unitPrice":5.00}]
                """)).andExpect(status().is5xxServerError());

        var operation = ArgumentCaptor.forClass(String.class);
        verify(products).deduct(eq("keyboard"), operation.capture(), eq(2));
        var rollback = inOrder(orders, products, carts);
        rollback.verify(orders).removeCheckoutOrders(BUYER_ID, CHECKOUT_ID);
        rollback.verify(products).restore("keyboard", operation.getValue(), 2);
        rollback.verify(products).restore("mouse", operation.getValue(), 1);
        rollback.verify(carts).release(BUYER_ID, operation.getValue());
        verify(carts, never()).finish(any(), any(), any(), any());
        assertThat(saved).isEmpty();
    }

    @Test
    void rejectsSellersBlankAddressesAndDuplicateProducts() throws Exception {
        String item = """
                {"productId":"keyboard","quantity":2,"unitPrice":12.55}
                """.strip();

        mvc.perform(request("SELLER", "42 Market Street", "[" + item + "]"))
                .andExpect(status().isForbidden());
        mvc.perform(request("CLIENT", "   ", "[" + item + "]"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.deliveryAddress").isString());
        mvc.perform(request("CLIENT", "42 Market Street", "[" + item + "," + item + "]"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.selectionUnique").isString());
        verifyNoInteractions(carts, products);
    }

    private Order saveOrder(Order order) {
        ReflectionTestUtils.setField(order, "id", new ObjectId());
        saved.add(order);
        return order;
    }

    private MockHttpServletRequestBuilder request(String role, String address, String items) {
        return request(role, address, "25.10", items);
    }

    private MockHttpServletRequestBuilder request(String role, String address, String total, String items) {
        return post("/orders").header("X-User-Id", BUYER_ID).header("X-User-Role", role)
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"checkoutId":"%s","deliveryAddress":"%s","paymentMethod":"PAY_ON_DELIVERY","totalAmount":%s,"items":%s}
                        """.formatted(CHECKOUT_ID, address, total, items));
    }

    private void cart(CartItem... items) {
        Instant now = Instant.now();
        when(carts.find(BUYER_ID)).thenReturn(new Cart(null, BUYER_ID, List.of(items), now, now));
    }

    private void product(String id, String name, String price, int stock) {
        catalog.put(id, new ProductDetails(id, name, new BigDecimal(price), stock, List.of(), "seller-" + id, "electronics"));
    }
}
