package ecom.order_service.helpers;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.util.List;
import java.util.Map;

import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;

import ecom.order_service.dto.response.ProductDetails;
import ecom.order_service.dto.response.CartResponse.Availability;
import ecom.order_service.dto.response.CartResponse.Item;
import ecom.order_service.exception.CartException;
import ecom.order_service.model.CartItem;
import ecom.order_service.service.CartProductClient;
import lombok.RequiredArgsConstructor;

@Component
@RequiredArgsConstructor
public class CartHelper {

    private final CartProductClient products;

    public ProductDetails checkProductIfExist(String productId) {
        return products.find(productId)
                .orElseThrow(() -> new CartException(HttpStatus.NOT_FOUND, "This product is no longer available."));
    }

    public void checkStock(int desired, int available) {
        if (desired > available) {
            throw insufficientStock(available);
        }
    }

    public CartException insufficientStock(int available) {
        return new CartException(HttpStatus.CONFLICT, "There is only " + available + "items available in stock.",
                Map.of("availableQuantity", available));
    }

    public List<Item> buildCartLines(List<CartItem> items) {
        Map<String, ProductDetails> productsById = findProducts(items);
        return items.stream()
                .map(item -> buildCartLine(item, productsById.get(item.getProductId())))
                .toList();
    }

    public Map<String, ProductDetails> findProducts(List<CartItem> items) {
        if (items.isEmpty()) {
            return Map.of();
        }
        List<String> productIds = items.stream().map(CartItem::getProductId).distinct().toList();
        return products.findAll(productIds);
    }

    public Availability availability(int requestedQuantity, ProductDetails product) {
        if (product == null) {
            return Availability.DELETED;
        }
        int availableQuantity = product.availableQuantity();
        if (availableQuantity == 0) {
            return Availability.OUT_OF_STOCK;
        }
        return requestedQuantity > availableQuantity ? Availability.INSUFFICIENT_STOCK : Availability.AVAILABLE;
    }

    public BigDecimal unitPrice(ProductDetails product) {
        return product.price().setScale(2, RoundingMode.HALF_UP);
    }

    private Item buildCartLine(CartItem item, ProductDetails product) {
        if (product == null) {
            return new Item(item.getProductId(), null, List.of(), item.getQuantity(), 0, null, null,
                    Availability.DELETED);
        }
        BigDecimal price = unitPrice(product);
        BigDecimal quantityTotalPrice = price.multiply(BigDecimal.valueOf(item.getQuantity()));
        return new Item(item.getProductId(), product.name(), product.mediaIds(), item.getQuantity(),
                product.availableQuantity(), price, quantityTotalPrice, availability(item.getQuantity(), product));
    }
}
