package ecom.order_service.dto.response;

import java.util.Map;

public record ErrorResponse(int code, String message, Map<String, ?> details) {
}
