package ecom.order_service.model;

import java.math.BigDecimal;

import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.FieldType;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;
import lombok.Value;

@Value
public class OrderItem {

    @NotBlank
    String productId;

    @NotBlank
    String sellerId;

    @NotBlank
    String productName;

    String category;

    @Positive
    int quantity;

    @NotNull
    @DecimalMin("0.01")
    @Field(targetType = FieldType.DECIMAL128)
    BigDecimal unitPrice;
}
