package ecom.order_service.order;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;

import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;
import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.FieldType;

@Document(collection = "orders")
@CompoundIndex(name = "orders_buyer_created_at", def = "{'buyerId': 1, 'createdAt': -1}")
public record Order(
        @Id ObjectId id,
        String buyerId,
        List<OrderItem> items,
        String status,
        @Field(targetType = FieldType.DECIMAL128) BigDecimal totalAmount,
        String deliveryAddress,
        Instant createdAt,
        Instant updatedAt) {
}
