package ecom.order_service.cart.dto.request;

import java.math.BigDecimal;

import jakarta.validation.constraints.*;

public record AddItemRequest(@NotBlank String productId,
        @NotNull @Positive @Digits(integer = 10, fraction = 0) @Max(Integer.MAX_VALUE) BigDecimal quantity) {
}
