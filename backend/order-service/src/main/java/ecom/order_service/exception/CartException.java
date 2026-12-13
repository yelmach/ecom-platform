package ecom.order_service.exception;

import java.util.Map;

import org.springframework.http.HttpStatus;

public class CartException extends RuntimeException {

    private final HttpStatus status;
    private final Map<String, Integer> details;

    public CartException(HttpStatus status, String message) {
        this(status, message, Map.of());
    }

    public CartException(HttpStatus status, String message, Map<String, Integer> details) {
        super(message);
        this.status = status;
        this.details = Map.copyOf(details);
    }

    public HttpStatus status() {
        return status;
    }

    public Map<String, Integer> details() {
        return details;
    }
}
