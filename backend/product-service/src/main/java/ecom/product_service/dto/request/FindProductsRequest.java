package ecom.product_service.dto.request;

import java.util.List;

import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;

public record FindProductsRequest(@NotEmpty List<@NotBlank String> productIds) {
}
