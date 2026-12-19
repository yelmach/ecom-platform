package ecom.order_service.model;

import org.springframework.data.annotation.PersistenceCreator;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.AllArgsConstructor;
import lombok.Value;

@Value
@AllArgsConstructor(onConstructor_ = @PersistenceCreator)
public class CartItem {

    @NotBlank
    String productId;

    @Positive
    @NotNull
    int quantity;

    String revision;

    public CartItem(String productId, int quantity) {
        this(productId, quantity, null);
    }
}
