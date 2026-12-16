package ecom.order_service.dto.request;

import java.math.BigDecimal;
import java.util.List;
import java.util.UUID;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.PositiveOrZero;

public record CreateOrderRequest(
        @NotNull UUID checkoutId,
        @NotBlank String deliveryAddress,
        @NotNull PaymentMethod paymentMethod,
        @NotNull @PositiveOrZero BigDecimal totalAmount,
        @NotEmpty List<@NotNull @Valid ReviewedItem> items) {

    public enum PaymentMethod {
        PAY_ON_DELIVERY
    }

    @AssertTrue(message = "Select each product only once.")
    public boolean isSelectionUnique() {
        return items == null || items.stream().map(item -> item == null ? null : item.productId())
                .distinct().count() == items.size();
    }

    public record ReviewedItem(
            @NotBlank String productId,
            @NotNull @Positive @Digits(integer = 10, fraction = 0) @DecimalMax("2147483647") BigDecimal quantity,
            @NotNull @PositiveOrZero BigDecimal unitPrice) {
    }
}
