package ecom.order_service.service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import ecom.order_service.dto.response.ProductDetails;
import ecom.order_service.exception.CartException;
import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class CartProductClient {

    private static final String STOCK_URI = "/internal/products/{id}/checkout-stock/{operationId}?quantity={quantity}";

    private final RestClient productRestClient;

    public Map<String, ProductDetails> findAll(List<String> productIds) {
        try {
            ProductDetails[] products = productRestClient.post()
                    .uri("/internal/products/lookup")
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(Map.of("productIds", productIds))
                    .retrieve()
                    .body(ProductDetails[].class);
            if (products == null) {
                throw serviceUnavailable();
            }

            Map<String, ProductDetails> productsById = new HashMap<>();
            for (ProductDetails product : products) {
                if (isIncomplete(product) || product.id() == null || product.id().isBlank()) {
                    throw serviceUnavailable();
                }
                productsById.put(product.id(), product);
            }
            return productsById;
        } catch (RestClientException ex) {
            throw serviceUnavailable();
        }
    }

    public Optional<ProductDetails> find(String productId) {
        try {
            ProductDetails product = productRestClient.get()
                    .uri("/products/{id}", productId)
                    .retrieve()
                    .body(ProductDetails.class);
            if (isIncomplete(product)) {
                throw serviceUnavailable();
            }
            return Optional.of(product);
        } catch (HttpClientErrorException.NotFound ex) {
            return Optional.empty();
        } catch (RestClientException ex) {
            throw serviceUnavailable();
        }
    }

    public boolean deduct(String productId, String operationId, int quantity) {
        try {
            productRestClient.put().uri(STOCK_URI, productId, operationId, quantity).retrieve().toBodilessEntity();
            return true;
        } catch (HttpClientErrorException.Conflict ex) {
            return false;
        } catch (RestClientException ex) {
            throw serviceUnavailable();
        }
    }

    public void restore(String productId, String operationId, int quantity) {
        try {
            productRestClient.delete().uri(STOCK_URI, productId, operationId, quantity).retrieve().toBodilessEntity();
        } catch (RestClientException ex) {
            throw serviceUnavailable();
        }
    }

    private boolean isIncomplete(ProductDetails product) {
        return product == null || product.name() == null || product.price() == null;
    }

    private CartException serviceUnavailable() {
        return new CartException(HttpStatus.SERVICE_UNAVAILABLE,
                "The product service is temporarily unavailable. Try again.");
    }
}
