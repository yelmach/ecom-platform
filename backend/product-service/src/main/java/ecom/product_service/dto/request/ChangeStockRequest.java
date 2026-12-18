package ecom.product_service.dto.request;

import jakarta.validation.constraints.Positive;

public record ChangeStockRequest(@Positive int quantity) {
}
