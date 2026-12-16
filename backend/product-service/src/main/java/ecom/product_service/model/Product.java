package ecom.product_service.model;

import java.time.LocalDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

import org.springframework.data.annotation.CreatedDate;
import org.springframework.data.annotation.Id;
import org.springframework.data.annotation.LastModifiedDate;
import org.springframework.data.mongodb.core.index.CompoundIndex;
import org.springframework.data.mongodb.core.mapping.Document;

import jakarta.validation.constraints.DecimalMin;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Size;
import lombok.AllArgsConstructor;
import lombok.Builder;
import lombok.Data;
import lombok.NoArgsConstructor;

@Document(collection = "products")
@CompoundIndex(name = "catalog_newest", def = "{'createdAt': -1, '_id': 1}")
@CompoundIndex(name = "catalog_category_newest", def = "{'category': 1, 'createdAt': -1, '_id': 1}")
@CompoundIndex(name = "catalog_price", def = "{'price': 1, '_id': 1}")
@CompoundIndex(name = "catalog_category_price", def = "{'category': 1, 'price': 1, '_id': 1}")
@Data
@NoArgsConstructor
@AllArgsConstructor
@Builder
public class Product {

    @Id
    private String id;

    @NotBlank(message = "Name is required")
    @Size(max = 120, message = "Name cannot exceed 120 characters")
    private String name;

    @Size(max = 2000, message = "Description cannot exceed 2000 characters")
    private String description;

    @NotNull(message = "Categorie must be selected")
    private String category;

    @NotNull(message = "Price is required")
    @DecimalMin(value = "0.01", message = "Price must be greater than 0")
    private Double price;

    @Min(value = 0, message = "Quantity cannot be negative")
    private Integer quantity;

    @NotBlank(message = "Seller ID is required")
    private String sellerId;

    @Builder.Default
    @NotNull(message = "Media IDs cannot be null")
    private List<@NotBlank(message = "Media ID cannot be blank") String> mediaIds = new ArrayList<>();

    private Map<String, CheckoutStock> checkoutStock;

    public record CheckoutStock(int quantity, boolean restored) {
    }

    @CreatedDate
    private LocalDateTime createdAt;

    @LastModifiedDate
    private LocalDateTime updatedAt;
}
