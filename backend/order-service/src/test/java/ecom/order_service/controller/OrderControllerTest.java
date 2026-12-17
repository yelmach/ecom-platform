package ecom.order_service.controller;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import ecom.order_service.dto.response.ProductDetails;
import ecom.order_service.exception.GlobalExceptionHandler;
import ecom.order_service.helpers.CartHelper;
import ecom.order_service.model.Cart;
import ecom.order_service.model.CartItem;
import ecom.order_service.repository.CartRepository;
import ecom.order_service.service.CartProductClient;
import ecom.order_service.service.OrderService;

class OrderControllerTest {

    private static final String ORDER_REQUEST = """
            {"items":[{"productId":"product-1","quantity":2,"reviewedUnitPrice":12.55}],
             "deliveryAddress":"12 Example Street","paymentMethod":"PAY_ON_DELIVERY"}
            """;

    private final CartRepository carts = mock(CartRepository.class);
    private final CartProductClient products = mock(CartProductClient.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new OrderController(new OrderService(carts, new CartHelper(products))))
            .setControllerAdvice(new GlobalExceptionHandler()).build();

    @Test
    void returnsVerifiedDetailsForSelectedItemsOnly() throws Exception {
        setCart(new CartItem("unselected", 1), new CartItem("product-1", 2));
        setProduct("12.546", 2);
        mvc.perform(post("/orders").header("X-User-Id", "buyer-1").header("X-User-Role", "CLIENT")
                .contentType(MediaType.APPLICATION_JSON).content(ORDER_REQUEST))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.items.length()").value(1))
                .andExpect(jsonPath("$.items[0].productName").value("Keyboard"))
                .andExpect(jsonPath("$.items[0].unitPrice").value(12.55))
                .andExpect(jsonPath("$.totalAmount").value(25.10))
                .andExpect(jsonPath("$.deliveryAddress").value("12 Example Street"))
                .andExpect(jsonPath("$.paymentMethod").value("PAY_ON_DELIVERY"));
    }

    @Test
    void rejectsSellers() throws Exception {
        mvc.perform(post("/orders").header("X-User-Id", "seller-1").header("X-User-Role", "SELLER")
                .contentType(MediaType.APPLICATION_JSON).content(ORDER_REQUEST))
                .andExpect(status().isForbidden());
    }

    @Test
    void validatesAddressPaymentMethodAndSelectedItems() throws Exception {
        String invalidRequest = ORDER_REQUEST.replace("12 Example Street", "  ")
                .replace("PAY_ON_DELIVERY", "CARD").replace("\"quantity\":2", "\"quantity\":1.5")
                .replace("\"reviewedUnitPrice\":12.55", "\"reviewedUnitPrice\":0");
        mvc.perform(post("/orders").header("X-User-Id", "buyer-1").header("X-User-Role", "CLIENT")
                .contentType(MediaType.APPLICATION_JSON).content(invalidRequest))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.deliveryAddress").isString())
                .andExpect(jsonPath("$.details.paymentMethod").isString())
                .andExpect(jsonPath("$.details['items[0].quantity']").isString())
                .andExpect(jsonPath("$.details['items[0].reviewedUnitPrice']").isString());
    }

    @Test
    void rejectsAddressesThatAreTooShortAfterTrimming() throws Exception {
        String request = ORDER_REQUEST.replace("12 Example Street", "   12 Main St   ");
        mvc.perform(post("/orders").header("X-User-Id", "buyer-1").header("X-User-Role", "CLIENT")
                .contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.deliveryAddress").isString());
    }

    @Test
    void reportsCartStockAndPriceIssuesTogether() throws Exception {
        setCart(new CartItem("product-1", 1));
        setProduct("15.00", 0);
        String request = ORDER_REQUEST.replace("}],", "},{\"productId\":\"removed\",\"quantity\":1,\"reviewedUnitPrice\":5}],");
        mvc.perform(post("/orders").header("X-User-Id", "buyer-1").header("X-User-Role", "CLIENT")
                .contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.details.items.length()").value(4))
                .andExpect(jsonPath("$.details.items[0].message").value("Cart quantity changed from 2 to 1."))
                .andExpect(jsonPath("$.details.items[1].productId").value("removed"))
                .andExpect(jsonPath("$.details.items[1].message").value("This item was removed from your cart."))
                .andExpect(jsonPath("$.details.items[2].productId").value("product-1"))
                .andExpect(jsonPath("$.details.items[2].message").value("This product is out of stock."))
                .andExpect(jsonPath("$.details.items[3].productId").value("product-1"))
                .andExpect(jsonPath("$.details.items[3].message").value("The unit price changed."))
                .andExpect(jsonPath("$.details.items[3].currentUnitPrice").value(15));
    }

    @Test
    void reportsDeletedOutOfStockAndInsufficientStockItems() throws Exception {
        setCart(new CartItem("product-1", 2), new CartItem("empty", 1), new CartItem("low", 2));
        String request = """
                {"items":[{"productId":"product-1","quantity":2,"reviewedUnitPrice":12.55},
                          {"productId":"empty","quantity":1,"reviewedUnitPrice":5},
                          {"productId":"low","quantity":2,"reviewedUnitPrice":5}],
                 "deliveryAddress":"12 Example Street","paymentMethod":"PAY_ON_DELIVERY"}
                """;
        when(products.findAll(List.of("product-1", "empty", "low"))).thenReturn(Map.of(
                "empty", new ProductDetails("empty", "Empty", BigDecimal.valueOf(5), 0, List.of()),
                "low", new ProductDetails("low", "Low", BigDecimal.valueOf(5), 1, List.of())));
        mvc.perform(post("/orders").header("X-User-Id", "buyer-1").header("X-User-Role", "CLIENT")
                .contentType(MediaType.APPLICATION_JSON).content(request))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.details.items[0].message").value("This product was removed from the catalog."))
                .andExpect(jsonPath("$.details.items[1].message").value("This product is out of stock."))
                .andExpect(jsonPath("$.details.items[2].message").value("Only 1 in stock."));
    }

    @Test
    void reportsCurrentPriceAndAcceptsReconfirmedPrice() throws Exception {
        setCart(new CartItem("product-1", 2));
        setProduct("15.00", 2);
        mvc.perform(post("/orders").header("X-User-Id", "buyer-1").header("X-User-Role", "CLIENT")
                .contentType(MediaType.APPLICATION_JSON).content(ORDER_REQUEST))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.details.items[0].currentUnitPrice").value(15));
        mvc.perform(post("/orders").header("X-User-Id", "buyer-1").header("X-User-Role", "CLIENT")
                .contentType(MediaType.APPLICATION_JSON).content(ORDER_REQUEST.replace("12.55", "15")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.totalAmount").value(30));
    }

    private void setCart(CartItem... items) {
        when(carts.find("buyer-1")).thenReturn(new Cart(null, "buyer-1", List.of(items), null, null));
    }

    private void setProduct(String price, int stock) {
        when(products.findAll(List.of("product-1"))).thenReturn(Map.of("product-1",
                new ProductDetails("product-1", "Keyboard", new BigDecimal(price), stock, List.of())));
    }
}
