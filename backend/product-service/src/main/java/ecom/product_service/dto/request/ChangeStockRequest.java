package ecom.product_service.dto.request;

import java.util.List;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;

import jakarta.validation.Valid;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Positive;

public record ChangeStockRequest(@NotEmpty List<@NotNull @Valid Item> items) {
    @JsonIgnoreProperties(ignoreUnknown = true)
    public record Item(@NotBlank String productId, @Positive int quantity) {
    }
}
