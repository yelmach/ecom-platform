package ecom.order_service.order;

import java.math.BigDecimal;

import org.springframework.data.mongodb.core.mapping.Field;
import org.springframework.data.mongodb.core.mapping.FieldType;

public record OrderItem(
        String productId,
        String sellerId,
        String productName,
        String category,
        int quantity,
        @Field(targetType = FieldType.DECIMAL128) BigDecimal unitPrice) {
}
