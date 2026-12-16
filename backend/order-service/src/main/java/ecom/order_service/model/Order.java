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

@Getter
@Document(collection = "orders")
@CompoundIndex(name = "order_buyer_created_at", def = "{'buyerId': 1, 'createdAt': -1}")
@CompoundIndex(name = "order_checkout_seller", def = "{'buyerId': 1, 'checkoutId': 1, 'sellerId': 1}",
        unique = true, partialFilter = "{'checkoutId': {'$exists': true}, 'sellerId': {'$exists': true}}")
public class Order {
    @Id
    ObjectId id;

    @NotBlank
    String buyerId;

    @NotEmpty
    List<@NotNull @Valid OrderItem> items;

    @NotNull
    OrderStatus status;

    List<OrderStatusChange> statusTimeline;

    @NotNull
    @Positive
    @Field(targetType = FieldType.DECIMAL128)
    BigDecimal totalAmount;

    @NotBlank
    String deliveryAddress;

    String checkoutId;

    String sellerId;

    String paymentMethod;

    Instant createdAt;

    Instant updatedAt;

    public static Order pending(String buyerId, String checkoutId, String sellerId, List<OrderItem> items,
            String deliveryAddress, Instant now) {
        Order order = new Order();
        order.buyerId = buyerId;
        order.checkoutId = checkoutId;
        order.sellerId = sellerId;
        order.items = items;
        order.status = OrderStatus.PENDING;
        order.statusTimeline = List.of(new OrderStatusChange(order.status, now, buyerId));
        order.paymentMethod = "PAY_ON_DELIVERY";
        order.totalAmount = items.stream()
                .map(item -> item.getUnitPrice().multiply(BigDecimal.valueOf(item.getQuantity())))
                .reduce(BigDecimal.ZERO, BigDecimal::add);
        order.deliveryAddress = deliveryAddress;
        order.createdAt = now;
        order.updatedAt = now;
        return order;
    }
}
