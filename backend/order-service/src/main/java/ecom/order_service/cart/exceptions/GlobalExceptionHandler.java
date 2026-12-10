package ecom.order_service.cart.exceptions;

import java.util.LinkedHashMap;
import java.util.Map;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import ecom.order_service.cart.controller.CartController;

@RestControllerAdvice(assignableTypes = CartController.class)
public class GlobalExceptionHandler {
    private static final Logger LOG = LoggerFactory.getLogger(GlobalExceptionHandler.class);

    @ExceptionHandler(CartException.class)
    ResponseEntity<ErrorResponse> cartError(CartException ex) {
        return error(ex.status(), ex.getMessage(), ex.details());
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ErrorResponse> invalidInput(MethodArgumentNotValidException ex) {
        Map<String, String> details = new LinkedHashMap<>();
        ex.getBindingResult().getFieldErrors().forEach(field -> details.put(field.getField(), field.getDefaultMessage()));
        return error(HttpStatus.BAD_REQUEST, "Check the cart request fields", details);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ErrorResponse> malformedInput() {
        return error(HttpStatus.BAD_REQUEST, "Malformed cart request", Map.of());
    }

    @ExceptionHandler(DataAccessException.class)
    ResponseEntity<ErrorResponse> storageError(DataAccessException ex) {
        LOG.warn("Failed to access cart storage", ex);
        return error(HttpStatus.SERVICE_UNAVAILABLE, "Cart is temporarily unavailable", Map.of());
    }

    private ResponseEntity<ErrorResponse> error(HttpStatus status, String message, Map<String, ?> details) {
        return ResponseEntity.status(status).body(new ErrorResponse(status.value(), message, details));
    }

    record ErrorResponse(int code, String message, Map<String, ?> details) {
    }
}
