package ecom.product_service.controller;

import java.util.List;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import ecom.product_service.dto.request.FindProductsRequest;
import ecom.product_service.dto.request.ChangeStockRequest;
import ecom.product_service.dto.request.ChangeStockRequest.Item;
import ecom.product_service.dto.response.ProductResponse;
import ecom.product_service.service.ProductService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.NotEmpty;
import jakarta.validation.constraints.NotNull;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/internal/products")
@RequiredArgsConstructor
public class InternalProductController {
    private final ProductService productService;

    @PostMapping("/lookup")
    public List<ProductResponse> findProducts(@Valid @RequestBody FindProductsRequest request) {
        return productService.findProductsByIds(request.productIds());
    }

    @PostMapping("/stock/deduct")
    public ResponseEntity<Void> deductStock(@RequestBody @NotEmpty List<@NotNull @Valid Item> items) {
        productService.deductStock(items);
        return ResponseEntity.noContent().build();
    }

    @PostMapping("/stock/restore")
    public ResponseEntity<Void> restoreStock(@RequestBody @NotEmpty List<@NotNull @Valid Item> items) {
        productService.restoreStock(items);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/{productId}/ownership")
    public ResponseEntity<Void> verifyOwnership(@PathVariable String productId,
            @RequestHeader("X-User-Id") String userId) {
        productService.verifyOwnership(productId, userId);
        return ResponseEntity.noContent().build();
    }
}
