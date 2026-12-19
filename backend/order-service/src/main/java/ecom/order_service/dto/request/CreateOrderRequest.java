package ecom.order_service.dto.request;

import java.math.BigDecimal;
import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.DecimalMax;
import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Digits;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Positive;
import jakarta.validation.constraints.Size;

public record CreateOrderRequest(
        @NotBlank @Pattern(regexp = "[0-9a-fA-F]{8}(?:-[0-9a-fA-F]{4}){3}-[0-9a-fA-F]{12}",
                message = "Checkout ID must be a UUID") String checkoutId,
        @NotEmpty List<@NotNull @Valid Item> items,
        @NotBlank @Size(min = 12, message = "Delivery address must be at least 12 characters") String deliveryAddress,
        @NotNull @Pattern(regexp = "PAY_ON_DELIVERY", message = "Pay on Delivery is required") String paymentMethod) {

    public CreateOrderRequest {
        if (deliveryAddress != null) {
            deliveryAddress = deliveryAddress.strip();
        }
    }

    public record Item(
            @NotBlank String productId,
            @NotNull @Positive @Digits(integer = 10, fraction = 0) @DecimalMax("2147483647") BigDecimal quantity,
            @NotNull @DecimalMin("0.01") BigDecimal reviewedUnitPrice) {
    }
}
