package ecom.product_service.controller;

import java.util.List;
import java.util.UUID;

import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import ecom.product_service.dto.request.FindProductsRequest;
import ecom.product_service.dto.response.ProductResponse;
import ecom.product_service.service.CheckoutStockService;
import ecom.product_service.service.ProductService;
import jakarta.validation.Valid;
import jakarta.validation.constraints.Positive;
import lombok.RequiredArgsConstructor;

@RestController
@RequestMapping("/internal/products")
@RequiredArgsConstructor
public class InternalProductController {
    private final ProductService productService;
    private final CheckoutStockService checkoutStock;

    @PostMapping("/lookup")
    public List<ProductResponse> findProducts(@Valid @RequestBody FindProductsRequest request) {
        return productService.findProductsByIds(request.productIds());
    }

    @GetMapping("/{productId}/ownership")
    public ResponseEntity<Void> verifyOwnership(@PathVariable String productId,
            @RequestHeader("X-User-Id") String userId) {
        productService.verifyOwnership(productId, userId);
        return ResponseEntity.noContent().build();
    }
    @PutMapping("/{productId}/checkout-stock/{operationId}")
    public ResponseEntity<Void> deductStock(@PathVariable String productId, @PathVariable UUID operationId,
            @RequestParam @Positive int quantity) {
        return checkoutStock.deduct(productId, operationId, quantity)
                ? ResponseEntity.noContent().build()
                : ResponseEntity.status(HttpStatus.CONFLICT).build();
    }

    @DeleteMapping("/{productId}/checkout-stock/{operationId}")
    public ResponseEntity<Void> restoreStock(@PathVariable String productId, @PathVariable UUID operationId,
            @RequestParam @Positive int quantity) {
        checkoutStock.restore(productId, operationId, quantity);
        return ResponseEntity.noContent().build();
    }
}
