package ecom.order_service.repository;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;

import java.time.Instant;
import java.util.List;

import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;

import ecom.order_service.model.Cart;
import ecom.order_service.model.CartItem;
import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class CartRepository {

    private final MongoOperations mongo;
    private static final String BUYER_ID = "buyerId";

    public Cart find(String buyerId) {
        return mongo.findOne(query(where(BUYER_ID).is(buyerId)), Cart.class);
    }

    public boolean insert(String buyerId, List<CartItem> items, Instant now) {
        try {
            mongo.insert(new Cart(null, buyerId, items, now, now));
            return true;
        } catch (DuplicateKeyException ex) {
            // Another request just created this buyer's cart.
            return false;
        }
    }

    public boolean replaceItems(Cart cart, List<CartItem> items, Instant now) {
        // Match the last-read items so concurrent edits can be retried without losing changes.
        Query previous = query(where(BUYER_ID).is(cart.getBuyerId()).and("items").is(cart.getItems()));
        return mongo.updateFirst(previous, updateItem(items, now), Cart.class).getMatchedCount() == 1;
    }

    public void clearCart(String buyerId, Instant now) {
        mongo.updateFirst(query(where(BUYER_ID).is(buyerId)), updateItem(List.of(), now), Cart.class);
    }

    private Update updateItem(List<CartItem> items, Instant now) {
        return new Update().set("items", items).set("updatedAt", now);
    }
}
