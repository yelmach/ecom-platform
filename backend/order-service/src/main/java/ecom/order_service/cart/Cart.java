package ecom.order_service.cart;

import java.time.Instant;
import java.util.List;

import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

@Document(collection = "carts")
public record Cart(
        @Id ObjectId id,
        @Indexed(unique = true) String buyerId,
        List<CartItem> items,
        Instant createdAt,
        Instant updatedAt) {
}
