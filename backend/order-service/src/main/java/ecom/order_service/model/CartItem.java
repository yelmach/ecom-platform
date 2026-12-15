package ecom.order_service.model;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Value;

@Value
public class CartItem {

    @NotBlank
    String productId;

    @Positive
    @NotNull
    int quantity;
}
