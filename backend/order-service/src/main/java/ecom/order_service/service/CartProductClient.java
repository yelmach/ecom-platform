package ecom.order_service.service;

import java.math.BigDecimal;
import java.util.List;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import ecom.order_service.exception.CartException;
import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class CartProductClient {

    private final RestClient productRestClient;

    public Optional<ProductDetails> find(String productId) {
        try {
            ProductDetails product = productRestClient.get()
                    .uri("/products/{id}", productId)
                    .retrieve()
                    .body(ProductDetails.class);
            if (product == null || product.name() == null || product.price() == null) {
                throw serviceUnavailable();
            }
            return Optional.of(product);
        } catch (HttpClientErrorException.NotFound ex) {
            return Optional.empty();
        } catch (RestClientException ex) {
            throw serviceUnavailable();
        }
    }

    private CartException serviceUnavailable() {
        return new CartException(HttpStatus.SERVICE_UNAVAILABLE, "The product service is temporarily unavailable. Try again.");
    }

    public record ProductDetails(String name, BigDecimal price, Integer quantity, List<String> mediaIds) {
        public int availableQuantity() {
            return quantity == null ? 0 : Math.max(0, quantity);
        }
    }
}
