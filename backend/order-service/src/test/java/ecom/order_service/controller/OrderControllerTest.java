package ecom.order_service.controller;

import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import ecom.order_service.exception.GlobalExceptionHandler;

class OrderControllerTest {

    private static final String ORDER_REQUEST = """
            {"items":[{"productId":"product-1","quantity":2}],
             "deliveryAddress":"12 Example Street","paymentMethod":"PAY_ON_DELIVERY"}
            """;

    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new OrderController())
            .setControllerAdvice(new GlobalExceptionHandler()).build();

    @Test
    void acknowledgesValidRequestsFromBuyers() throws Exception {
        mvc.perform(post("/orders").header("X-User-Id", "buyer-1").header("X-User-Role", "CLIENT")
                .contentType(MediaType.APPLICATION_JSON).content(ORDER_REQUEST))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.message").value("Order request received successfully."));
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
                .replace("PAY_ON_DELIVERY", "CARD").replace("\"quantity\":2", "\"quantity\":1.5");
        mvc.perform(post("/orders").header("X-User-Id", "buyer-1").header("X-User-Role", "CLIENT")
                .contentType(MediaType.APPLICATION_JSON).content(invalidRequest))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.details.deliveryAddress").isString())
                .andExpect(jsonPath("$.details.paymentMethod").isString())
                .andExpect(jsonPath("$.details['items[0].quantity']").isString());
    }
}
