package ecom.order_service.cart.client;

import java.math.BigDecimal;
import java.util.List;
import java.util.Map;
import java.util.function.Function;
import java.util.stream.Collectors;

import org.springframework.cloud.client.loadbalancer.LoadBalanced;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;

import ecom.order_service.cart.exceptions.CartException;

@Component
public class CartProductClient {
    private final RestClient client;

    CartProductClient(@LoadBalanced RestClient.Builder builder) {
        this.client = builder.clone().baseUrl("http://product-service").build();
    }

    public Map<String, Product> find(List<String> ids) {
        if (ids.isEmpty()) {
            return Map.of();
        }

        try {
            List<Product> products = client.post().uri("/internal/products/cart-lookup")
                    .body(ids).retrieve().requiredBody(new ParameterizedTypeReference<>() {});
            return products.stream().collect(Collectors.toMap(Product::id, Function.identity()));
        } catch (RestClientException | IllegalStateException ex) {
            throw new CartException(HttpStatus.SERVICE_UNAVAILABLE, "Product information is temporarily unavailable");
        }
    }

    public record Product(String id, String name, BigDecimal price, Integer quantity, List<String> mediaIds) {
        public int availableQuantity() {
            return quantity == null ? 0 : quantity;
        }
    }
}
