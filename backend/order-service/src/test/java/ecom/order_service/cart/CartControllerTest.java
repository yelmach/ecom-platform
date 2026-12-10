package ecom.order_service.cart;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.math.BigDecimal;
import java.util.List;

import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import ecom.order_service.cart.controller.CartController;
import ecom.order_service.cart.dto.response.CartResponse;
import ecom.order_service.cart.exceptions.GlobalExceptionHandler;
import ecom.order_service.cart.services.CartService;

class CartControllerTest {
    private final CartService service = mock(CartService.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new CartController(service))
            .setControllerAdvice(new GlobalExceptionHandler()).build();

    @Test
    void guestAndSellerCannotReadCart() throws Exception {
        mvc.perform(get("/cart")).andExpect(status().isUnauthorized());
        mvc.perform(get("/cart").header("X-User-Id", "seller").header("X-User-Role", "SELLER"))
                .andExpect(status().isForbidden());
        verifyNoInteractions(service);
    }

    @Test
    void everyRequestUsesItsOwnBuyerIdentity() throws Exception {
        when(service.read("buyer-a")).thenReturn(new CartResponse(List.of(), new BigDecimal("12.00")));
        when(service.read("buyer-b")).thenReturn(new CartResponse(List.of(), BigDecimal.ZERO));

        mvc.perform(get("/cart").header("X-User-Id", "buyer-a").header("X-User-Role", "CLIENT"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalAmount").value(12.00));
        mvc.perform(get("/cart").header("X-User-Id", "buyer-b").header("X-User-Role", "CLIENT"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.totalAmount").value(0));
        mvc.perform(delete("/cart").header("X-User-Id", "buyer-b").header("X-User-Role", "CLIENT"))
                .andExpect(status().isNoContent());
        verify(service).clear("buyer-b");
    }

    @Test
    void fractionalAndZeroQuantitiesAreRejected() throws Exception {
        for (String quantity : List.of("1.5", "0", "2147483648")) {
            mvc.perform(post("/cart/items").header("X-User-Id", "buyer-a").header("X-User-Role", "CLIENT")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"productId\":\"keyboard\",\"quantity\":" + quantity + "}"))
                    .andExpect(status().isBadRequest()).andExpect(jsonPath("$.details.quantity").exists());
        }
        verifyNoInteractions(service);
    }
}
