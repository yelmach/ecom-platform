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
import lombok.Getter;
import lombok.NoArgsConstructor;

@Document(collection = "orders")
@CompoundIndex(name = "order_buyer_created_at", def = "{'buyerId': 1, 'createdAt': -1}")
@CompoundIndex(name = "order_buyer_checkout", def = "{'buyerId': 1, 'checkoutId': 1}")
@CompoundIndex(name = "order_checkout_item_seller_unique", def = "{'buyerId': 1, 'checkoutId': 1, 'items.sellerId': 1}", unique = true, partialFilter = "{'checkoutId': {'$exists': true}, 'items.sellerId': {'$exists': true}}")
@Getter
@NoArgsConstructor
public class Order {
    @Id
    ObjectId id;

    @NotBlank
    String buyerId;

    String checkoutId;
    Integer checkoutItemCount;

    @NotEmpty
    List<@NotNull @Valid OrderItem> items;

    @NotNull
    OrderStatus status;

    @NotNull
    @Positive
    @Field(targetType = FieldType.DECIMAL128)
    BigDecimal totalAmount;

    @NotBlank
    String deliveryAddress;

    Instant createdAt;

    Instant updatedAt;

    public Order(String buyerId, String checkoutId, int checkoutItemCount, List<OrderItem> items,
            String deliveryAddress, Instant now) {
        this.id = new ObjectId();
        this.buyerId = buyerId;
        this.checkoutId = checkoutId;
        this.checkoutItemCount = checkoutItemCount;
        this.items = List.copyOf(items);
        this.status = OrderStatus.PENDING;
        this.totalAmount = this.items.stream()
                .map(item -> item.getUnitPrice().multiply(BigDecimal.valueOf(item.getQuantity())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        this.deliveryAddress = deliveryAddress;
        this.createdAt = now;
        this.updatedAt = now;
    }
}
