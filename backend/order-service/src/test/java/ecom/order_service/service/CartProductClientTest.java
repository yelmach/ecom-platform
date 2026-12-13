package ecom.order_service.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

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

import ecom.order_service.exception.CartException;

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
                        {"name":"Keyboard","price":125.50,"quantity":4,"mediaIds":["front","back"]}
                        """, MediaType.APPLICATION_JSON));

        var product = client.find(PRODUCT_ID).orElseThrow();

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
    void reportsAnUpstreamFailureAsServiceUnavailable() {
        server.expect(requestTo(PRODUCT_URL)).andRespond(withStatus(HttpStatus.INTERNAL_SERVER_ERROR));

        assertThatExceptionOfType(CartException.class).isThrownBy(() -> client.find(PRODUCT_ID))
                .satisfies(error -> assertThat(error.status()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
    }

    @ParameterizedTest
    @ValueSource(strings = {"", "{\"price\":125.50}", "{\"name\":\"Keyboard\"}"})
    void reportsIncompleteProductDetailsAsServiceUnavailable(String body) {
        server.expect(requestTo(PRODUCT_URL)).andRespond(withSuccess(body, MediaType.APPLICATION_JSON));

        assertThatExceptionOfType(CartException.class).isThrownBy(() -> client.find(PRODUCT_ID))
                .satisfies(error -> assertThat(error.status()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE));
    }
}
