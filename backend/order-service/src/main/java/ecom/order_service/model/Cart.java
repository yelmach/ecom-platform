package ecom.order_service.model;

import java.time.Instant;
import java.util.List;

import org.bson.types.ObjectId;
import org.springframework.data.annotation.Id;
import org.springframework.data.mongodb.core.index.Indexed;
import org.springframework.data.mongodb.core.mapping.Document;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.AllArgsConstructor;
import lombok.Value;

@Value
@AllArgsConstructor
@Document(collection = "carts")
public class Cart {
    @Id
    ObjectId id;

    @NotBlank
    @Indexed(unique = true)
    String buyerId;

    @NotNull
    List<@NotNull @Valid CartItem> items;

    Instant createdAt;

    Instant updatedAt;
}
