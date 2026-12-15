package ecom.order_service.controller;

import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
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
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import ecom.order_service.dto.request.AddCartItemRequest;
import ecom.order_service.dto.response.CartResponse;
import ecom.order_service.exception.CartException;
import ecom.order_service.exception.GlobalExceptionHandler;
import ecom.order_service.service.CartService;

class CartControllerTest {

    private static final String BUYER = "buyer-1";
    private static final String USER_ID = "X-User-Id";
    private static final String ROLE = "X-User-Role";
    private final CartService service = mock(CartService.class);
    private final MockMvc mvc = MockMvcBuilders.standaloneSetup(new CartController(service))
            .setControllerAdvice(new GlobalExceptionHandler()).build();

    @Test
    void rejectsMissingHeadersAndInvalidBuyerIdentity() throws Exception {
        mvc.perform(get("/cart").header(ROLE, "CLIENT"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Missing required header: " + USER_ID));
        mvc.perform(get("/cart").header(USER_ID, BUYER))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Missing required header: " + ROLE));
        mvc.perform(get("/cart").header(USER_ID, " ").header(ROLE, "CLIENT"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.status").value(401));
        mvc.perform(get("/cart").header(USER_ID, "seller-1").header(ROLE, "SELLER"))
                .andExpect(status().isForbidden())
                .andExpect(jsonPath("$.status").value(403));
        verifyNoInteractions(service);
    }

    @Test
    void rejectsUnsupportedMethod() throws Exception {
        mvc.perform(get("/cart/items/item-1").header(USER_ID, BUYER).header(ROLE, "CLIENT"))
                .andExpect(status().isMethodNotAllowed())
                .andExpect(jsonPath("$.status").value(405))
                .andExpect(jsonPath("$.message").value("Method not allowed"));
        verifyNoInteractions(service);
    }

    @Test
    void rejectsUnsupportedContentType() throws Exception {
        mvc.perform(post("/cart/items").header(USER_ID, BUYER).header(ROLE, "CLIENT")
                .contentType(MediaType.TEXT_PLAIN).content("item-1"))
                .andExpect(status().isUnsupportedMediaType())
                .andExpect(jsonPath("$.status").value(415));
        verifyNoInteractions(service);
    }

    @Test
    void usesOnlyTheGatewayIdentityAndRoutesAllMutations() throws Exception {
        when(service.getCart(BUYER)).thenReturn(new CartResponse(List.of(), BigDecimal.ZERO));
        mvc.perform(get("/cart").queryParam("buyerId", "another-buyer").header(USER_ID, BUYER).header(ROLE,
                "CLIENT"))
                .andExpect(status().isOk()).andExpect(jsonPath("$.items").isEmpty());
        mvc.perform(post("/cart/items").header(USER_ID, BUYER).header(ROLE, "CLIENT")
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"productId":"item-1","quantity":2}
                        """))
                .andExpect(status().isNoContent());
        mvc.perform(patch("/cart/items/item-1").header(USER_ID, BUYER).header(ROLE, "CLIENT")
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"quantity":1}
                        """))
                .andExpect(status().isNoContent());
        mvc.perform(delete("/cart/items/item-1").header(USER_ID, BUYER).header(ROLE, "CLIENT"))
                .andExpect(status().isNoContent());
        mvc.perform(delete("/cart").header(USER_ID, BUYER).header(ROLE, "CLIENT"))
                .andExpect(status().isNoContent());

        verify(service).getCart(BUYER);
        verify(service).addToCart(BUYER, new AddCartItemRequest("item-1", BigDecimal.valueOf(2)));
        verify(service).updateItemQuantity(BUYER, "item-1", 1);
        verify(service).remove(BUYER, "item-1");
        verify(service).clearCart(BUYER);
    }

    @Test
    void rejectsNonPositiveFractionalAndOverflowingQuantities() throws Exception {
        for (String value : List.of("0", "-1", "1.5", "2147483648", "null")) {
            mvc.perform(patch("/cart/items/item-1").header(USER_ID, BUYER).header(ROLE, "CLIENT")
                    .contentType(MediaType.APPLICATION_JSON)
                    .content("{\"quantity\":" + value + "}"))
                    .andExpect(status().isBadRequest())
                    .andExpect(jsonPath("$.status").value(400))
                    .andExpect(jsonPath("$.message").value("Validation failed"))
                    .andExpect(jsonPath("$.details.quantity").isString());
        }
        verifyNoInteractions(service);
    }

    @Test
    void reportsStockConflictWithAvailableQuantity() throws Exception {
        doThrow(new CartException(HttpStatus.CONFLICT, "Only 2 items are available.", Map.of("availableQuantity", 2)))
                .when(service).updateItemQuantity(BUYER, "item-1", 3);

        mvc.perform(patch("/cart/items/item-1").header(USER_ID, BUYER).header(ROLE, "CLIENT")
                .contentType(MediaType.APPLICATION_JSON).content("""
                        {"quantity":3}
                        """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.status").value(409))
                .andExpect(jsonPath("$.message").value("Only 2 items are available."))
                .andExpect(jsonPath("$.details.availableQuantity").value(2));
    }

    @Test
    void returnsTheStandardErrorResponseForMalformedJson() throws Exception {
        mvc.perform(patch("/cart/items/item-1").header(USER_ID, BUYER).header(ROLE, "CLIENT")
                .contentType(MediaType.APPLICATION_JSON).content("{"))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.status").value(400))
                .andExpect(jsonPath("$.message").value("Malformed JSON request"));
        verifyNoInteractions(service);
    }

    @Test
    void returnsSafeMessagesForStorageAndUnexpectedFailures() throws Exception {
        when(service.getCart(BUYER))
                .thenThrow(new DataAccessResourceFailureException("MongoDB connection failed"))
                .thenThrow(new IllegalStateException("Unexpected implementation detail"));

        mvc.perform(get("/cart").header(USER_ID, BUYER).header(ROLE, "CLIENT"))
                .andExpect(status().isServiceUnavailable())
                .andExpect(jsonPath("$.status").value(503))
                .andExpect(jsonPath("$.message").value("The cart is temporarily unavailable. Try again."));
        mvc.perform(get("/cart").header(USER_ID, BUYER).header(ROLE, "CLIENT"))
                .andExpect(status().isInternalServerError())
                .andExpect(jsonPath("$.status").value(500))
                .andExpect(jsonPath("$.message").value("Internal server error"));
    }
}
