package ecom.order_service.dto.request;

import java.util.List;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

public record CreateOrderRequest(
        @NotEmpty List<@NotNull @Valid AddCartItemRequest> items,
        @NotBlank @Size(min = 12, message = "Delivery address must be at least 12 characters") String deliveryAddress,
        @NotNull @Pattern(regexp = "PAY_ON_DELIVERY", message = "Pay on Delivery is required") String paymentMethod) {
}
