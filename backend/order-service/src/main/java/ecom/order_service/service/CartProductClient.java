package ecom.order_service.service;

import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Optional;

import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import ecom.order_service.dto.response.ProductDetails;
import ecom.order_service.dto.response.ErrorResponse;
import ecom.order_service.exception.CartException;
import ecom.order_service.model.CartItem;
import ecom.order_service.model.OrderItem;
import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class CartProductClient {

    private final RestClient productRestClient;

    public void deductStock(List<CartItem> items) {
        try {
            changeStock("deduct", items, null);
        } catch (HttpClientErrorException.Conflict ex) {
            ErrorResponse error = ex.getResponseBodyAs(ErrorResponse.class);
            String message = error == null || error.message() == null || error.message().isBlank()
                    ? "Stock changed during checkout. Review your cart and confirm again."
                    : error.message();
            throw new ResponseStatusException(HttpStatus.CONFLICT, message, ex);
        }
    }

    public void restoreStock(List<CartItem> items) {
        changeStock("restore", items, null);
    }

    public void restoreCancelledOrderStock(String orderId, List<OrderItem> items) {
        changeStock("restore", items, Objects.requireNonNull(orderId, "orderId"));
    }

    private void changeStock(String operation, List<?> items, String orderId) {
        String path = "/internal/products/stock/{operation}";
        var request = productRestClient.post();
        var target = orderId == null
                ? request.uri(path, operation)
                : request.uri(path + "/{orderId}", operation, orderId);

        var response = target.contentType(MediaType.APPLICATION_JSON)
                .body(items)
                .retrieve()
                .toBodilessEntity();

        if (!response.getStatusCode().isSameCodeAs(HttpStatus.NO_CONTENT)) {
            throw new RestClientException("Stock update did not return the expected confirmation");
        }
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
