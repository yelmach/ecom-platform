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
import ecom.order_service.dto.response.StockDeduction;
import ecom.order_service.exception.CartException;
import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class CartProductClient {

    private final RestClient productRestClient;

    public StockDeduction deductStock(String productId, int quantity) {
        StockDeduction result = stockChange(productId, "deduct", quantity).body(StockDeduction.class);
        if (result == null || (!result.deducted() && result.message() == null)) {
            throw new RestClientException("Invalid stock deduction response");
        }
        return result;
    }

    public void restoreStock(String productId, int quantity) {
        stockChange(productId, "restore", quantity).toBodilessEntity();
    }

    private RestClient.ResponseSpec stockChange(String productId, String operation, int quantity) {
        return productRestClient.post()
                .uri("/internal/products/{productId}/stock/{operation}", productId, operation)
                .contentType(MediaType.APPLICATION_JSON)
                .body(Map.of("quantity", quantity))
                .retrieve();
    }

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

    private boolean isIncomplete(ProductDetails product) {
        return product == null || product.name() == null || product.price() == null;
    }

    private CartException serviceUnavailable() {
        return new CartException(HttpStatus.SERVICE_UNAVAILABLE,
                "The product service is temporarily unavailable. Try again.");
    }
}
