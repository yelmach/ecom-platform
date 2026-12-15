package ecom.order_service.model;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.FieldType;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

@Document(collection = "orders")
@CompoundIndex(name = "order_buyer_created_at", def = "{'buyerId': 1, 'createdAt': -1}")
public class Order {
    @Id
    ObjectId id;

    @NotBlank
    String buyerId;

    @NotEmpty
    List<@NotNull @Valid OrderItem> items;

    @NotNull
    String status;

    @NotNull
    @Positive
    @Field(targetType = FieldType.DECIMAL128)
    BigDecimal totalAmount;

    @NotBlank
    String deliveryAddress;

    Instant createdAt;

    Instant updatedAt;
}
