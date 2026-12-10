package ecom.order_service.cart.exceptions;

import java.util.Map;

import org.springframework.http.HttpStatus;

public class CartException extends RuntimeException {
    private final HttpStatus status;
    private final Map<String, Object> details;

    public CartException(HttpStatus status, String message) {
        this(status, message, Map.of());
    }

    public CartException(HttpStatus status, String message, Map<String, Object> details) {
        super(message);
        this.status = status;
        this.details = details;
    }

    public HttpStatus status() {
        return status;
    }

    public Map<String, Object> details() {
        return details;
    }
}
