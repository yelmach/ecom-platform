package ecom.order_service.exception;

import java.util.LinkedHashMap;
import java.util.Map;

import org.springframework.dao.DataAccessException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.HttpMediaTypeNotSupportedException;
import org.springframework.web.HttpRequestMethodNotSupportedException;
import org.springframework.web.bind.MethodArgumentNotValidException;
import org.springframework.web.bind.MissingRequestHeaderException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

import ecom.order_service.dto.response.ErrorResponse;

@RestControllerAdvice
public class GlobalErrorHandler {

    @ExceptionHandler(CartException.class)
    ResponseEntity<ErrorResponse> cartError(CartException error) {
        return response(error.status(), error.getMessage(), error.details());
    }

    @ExceptionHandler(MissingRequestHeaderException.class)
    ResponseEntity<ErrorResponse> missingHeader(MissingRequestHeaderException error) {
        return switch (error.getHeaderName()) {
            case "X-User-Id" -> response(HttpStatus.UNAUTHORIZED, "Sign in to use your cart.", Map.of());
            case "X-User-Role" -> response(HttpStatus.FORBIDDEN, "Only buyers can use the cart.", Map.of());
            default -> response(HttpStatus.BAD_REQUEST, "A required request header is missing.",
                    Map.of("header", error.getHeaderName()));
        };
    }

    @ExceptionHandler({HttpRequestMethodNotSupportedException.class, HttpMediaTypeNotSupportedException.class})
    ResponseEntity<ErrorResponse> unsupportedRequest(org.springframework.web.ErrorResponse error) {
        var status = error.getStatusCode();
        return ResponseEntity.status(status)
                .headers(error.getHeaders())
                .body(new ErrorResponse(status.value(), error.getBody().getDetail(), Map.of()));
    }

    @ExceptionHandler(MethodArgumentNotValidException.class)
    ResponseEntity<ErrorResponse> validationError(MethodArgumentNotValidException error) {
        Map<String, String> details = new LinkedHashMap<>();
        error.getBindingResult().getFieldErrors()
                .forEach(field -> details.putIfAbsent(field.getField(), field.getDefaultMessage()));
        return response(HttpStatus.BAD_REQUEST, "Enter a product and a positive whole quantity.", details);
    }

    @ExceptionHandler(HttpMessageNotReadableException.class)
    ResponseEntity<ErrorResponse> invalidJson() {
        return response(HttpStatus.BAD_REQUEST, "The request body is invalid.", Map.of());
    }

    @ExceptionHandler(DataAccessException.class)
    ResponseEntity<ErrorResponse> storageUnavailable() {
        return response(HttpStatus.SERVICE_UNAVAILABLE, "The cart is temporarily unavailable. Try again.", Map.of());
    }

    private ResponseEntity<ErrorResponse> response(HttpStatus status, String message, Map<String, ?> details) {
        return ResponseEntity.status(status).body(new ErrorResponse(status.value(), message, details));
    }
}
