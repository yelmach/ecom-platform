package ecom.product_service.service;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;

import java.util.UUID;

import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;

import ecom.product_service.model.Product;
import ecom.product_service.model.Product.CheckoutStock;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class CheckoutStockService {
    private final MongoOperations mongo;
    private static final String QUANTITY = "quantity";

    public boolean deduct(String productId, UUID operationId, int quantity) {
        String marker = marker(operationId);
        var available = query(where("id").is(productId).and(QUANTITY).gte(quantity).and(marker).exists(false));
        var deduct = new Update().inc(QUANTITY, -quantity).set(marker, new CheckoutStock(quantity, false));
        if (mongo.updateFirst(available, deduct, Product.class).getMatchedCount() == 1) {
            return true;
        }

        var product = mongo.findById(productId, Product.class);
        var stock = product == null || product.getCheckoutStock() == null
                ? null
                : product.getCheckoutStock().get(operationId.toString());
        return stock != null && !stock.restored() && stock.quantity() == quantity;
    }

    public void restore(String productId, UUID operationId, int quantity) {
        String marker = marker(operationId);
        var restored = new CheckoutStock(quantity, true);
        // Fence late deductions even if this request arrives before the deduction.
        var untouched = query(where("id").is(productId).and(marker).exists(false));
        if (mongo.updateFirst(untouched, new Update().set(marker, restored), Product.class).getMatchedCount() == 1) {
            return;
        }

        var deducted = query(where("id").is(productId)
                .and(marker + ".restored").is(false).and(marker + ".quantity").is(quantity));
        var restore = new Update().inc(QUANTITY, quantity).set(marker, restored);
        if (mongo.updateFirst(deducted, restore, Product.class).getMatchedCount() == 1) {
            return;
        }

        var product = mongo.findById(productId, Product.class);
        if (product != null && (product.getCheckoutStock() == null
                || !restored.equals(product.getCheckoutStock().get(operationId.toString())))) {
            throw new ResponseStatusException(HttpStatus.CONFLICT, "The checkout stock change could not be restored.");
        }
    }

    private String marker(UUID operationId) {
        return "checkoutStock." + operationId;
    }
}
