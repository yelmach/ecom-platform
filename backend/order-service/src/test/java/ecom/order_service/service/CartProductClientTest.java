package ecom.order_service.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import java.util.List;

import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;
import org.springframework.web.server.ResponseStatusException;

import ecom.order_service.exception.CartException;
import ecom.order_service.model.CartItem;

class CartProductClientTest {

    private static final String PRODUCT_ID = "item-1";
    private static final String PRODUCT_SERVICE = "http://product-service";
    private static final String PRODUCT_URL = PRODUCT_SERVICE + "/products/" + PRODUCT_ID;

    private MockRestServiceServer server;
    private CartProductClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder().baseUrl(PRODUCT_SERVICE);
        server = MockRestServiceServer.bindTo(builder).build();
        client = new CartProductClient(builder.build());
    }

    @AfterEach
    void verifyRequests() {
        server.verify();
    }

    @Test
    void readsCurrentProductDetailsAndImageOrder() {
        server.expect(requestTo(PRODUCT_URL)).andExpect(method(HttpMethod.GET))
                .andRespond(withSuccess("""
                        {"id":"item-1","name":"Keyboard","price":125.50,"quantity":4,"mediaIds":["front","back"]}
                        """, MediaType.APPLICATION_JSON));

        var product = client.find(PRODUCT_ID).orElseThrow();

        assertThat(product.id()).isEqualTo(PRODUCT_ID);
        assertThat(product.name()).isEqualTo("Keyboard");
        assertThat(product.price()).isEqualByComparingTo("125.50");
        assertThat(product.availableQuantity()).isEqualTo(4);
        assertThat(product.mediaIds()).containsExactly("front", "back");
    }

    @Test
    void recognizesADeletedProduct() {
        server.expect(requestTo(PRODUCT_URL)).andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThat(client.find(PRODUCT_ID)).isEmpty();
    }

    @Test
    void sendsTheFullStockListAndForwardsTheConflictMessage() {
        var items = List.of(new CartItem(PRODUCT_ID, 2, "cart-revision"), new CartItem("mouse", 1));
        String body = """
                [
                  {"productId":"item-1","quantity":2,"revision":"cart-revision"},
                  {"productId":"mouse","quantity":1}
                ]
                """;
        server.expect(requestTo(PRODUCT_SERVICE + "/internal/products/stock/deduct"))
                .andExpect(method(HttpMethod.POST)).andExpect(content().json(body))
                .andRespond(withStatus(HttpStatus.CONFLICT).contentType(MediaType.APPLICATION_JSON)
                        .body("""
                                {"status":409,"message":"Mouse is out of stock."}
                                """));
        server.expect(requestTo(PRODUCT_SERVICE + "/internal/products/stock/restore"))
                .andExpect(method(HttpMethod.POST)).andExpect(content().json(body))
                .andRespond(withStatus(HttpStatus.NO_CONTENT));

        assertThatExceptionOfType(ResponseStatusException.class).isThrownBy(() -> client.deductStock(items))
                .satisfies(error -> {
                    assertThat(error.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(error.getReason()).isEqualTo("Mouse is out of stock.");
                });
        client.restoreStock(items);
    }

    @Test
    void requestsAllCartProductsAtOnceAndUsesTheIdsReturnedByProductService() {
        server.expect(requestTo(PRODUCT_SERVICE + "/internal/products/lookup"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(content().json("""
                        {"productIds":["507F1F77BCF86CD799439011","deleted","mouse"]}
                        """))
                .andRespond(withSuccess(
                        """
                                [
                                  {"id":"mouse","name":"Mouse","price":10.25,"quantity":3,"mediaIds":[]},
                                  {"id":"507f1f77bcf86cd799439011","name":"Keyboard","price":125.50,"quantity":4,"mediaIds":["front"]}
                                ]
                                """,
                        MediaType.APPLICATION_JSON));

        var products = client.findAll(List.of("507F1F77BCF86CD799439011", "deleted", "mouse"));

        assertThat(products).containsOnlyKeys("mouse", "507f1f77bcf86cd799439011");
        assertThat(products.get("507f1f77bcf86cd799439011").mediaIds()).containsExactly("front");
    }

    @Test
    void acceptsAnEmptyProductListWhenNothingMatches() {
        server.expect(requestTo(PRODUCT_SERVICE + "/internal/products/lookup"))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));

        assertThat(client.findAll(List.of("deleted"))).isEmpty();
    }

    @Test
    void reportsFailedProductLookupAsServiceUnavailable() {
        server.expect(requestTo(PRODUCT_SERVICE + "/internal/products/lookup"))
                .andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));
        var productIds = List.of(PRODUCT_ID);

        assertThatExceptionOfType(CartException.class).isThrownBy(() -> client.findAll(productIds))
                .satisfies(error -> assertThat(error.status()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
    }

    @ParameterizedTest
    @ValueSource(strings = { "", "[null]", "[{\"name\":\"Keyboard\",\"price\":125.50}]",
            "[{\"id\":\" \",\"name\":\"Keyboard\",\"price\":125.50}]" })
    void reportsIncompleteBatchResponsesAsServiceUnavailable(String body) {
        server.expect(requestTo(PRODUCT_SERVICE + "/internal/products/lookup"))
                .andRespond(withSuccess(body, MediaType.APPLICATION_JSON));
        var productIds = List.of(PRODUCT_ID);

        assertThatExceptionOfType(CartException.class)
                .isThrownBy(() -> client.findAll(productIds))
                .satisfies(error -> assertThat(error.status()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
    }

    @Test
    void reportsAnUpstreamFailureAsServiceUnavailable() {
        server.expect(requestTo(PRODUCT_URL)).andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

        assertThatExceptionOfType(CartException.class).isThrownBy(() -> client.find(PRODUCT_ID))
                .satisfies(error -> assertThat(error.status()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
    }

    @ParameterizedTest
    @ValueSource(strings = { "", "{\"price\":125.50}", "{\"name\":\"Keyboard\"}" })
    void reportsIncompleteProductDetailsAsServiceUnavailable(String body) {
        server.expect(requestTo(PRODUCT_URL)).andRespond(withSuccess(body, MediaType.APPLICATION_JSON));

        assertThatExceptionOfType(CartException.class).isThrownBy(() -> client.find(PRODUCT_ID))
                .satisfies(error -> assertThat(error.status()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
    }
}
