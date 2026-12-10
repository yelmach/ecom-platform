package ecom.order_service.cart.repository;

import java.time.Instant;
import java.util.List;

import org.bson.Document;
import org.bson.types.ObjectId;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;

import ecom.order_service.cart.models.Cart;
import ecom.order_service.cart.models.CartItem;
import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class CartRepository {
    private final MongoTemplate mongo;

    public Cart find(String buyerId) {
        return mongo.findOne(Query.query(Criteria.where("buyerId").is(buyerId)), Cart.class);
    }

    public boolean write(String buyerId, Cart previous, List<CartItem> items) {
        Instant now = Instant.now();
        if (previous == null) {
            try {
                mongo.insert(new Cart(new ObjectId().toHexString(), buyerId, items, now, now));
                return true;
            } catch (DuplicateKeyException ex) {
                // Another request created this buyer's cart first. Read it again before retrying.
                return false;
            }
        }

        // Save only if the cart still has the items used to calculate this change.
        Query unchangedCart = Query.query(Criteria.where("buyerId").is(buyerId).and("items").is(previous.items()));
        return mongo.updateFirst(unchangedCart, new Update().set("items", items).set("updatedAt", now), Cart.class)
                .getMatchedCount() == 1;
    }

    public void remove(String buyerId, String productId) {
        updateItems(Criteria.where("buyerId").is(buyerId).and("items.productId").is(productId),
                new Update().pull("items", new Document("productId", productId)));
    }

    public void clear(String buyerId) {
        updateItems(Criteria.where("buyerId").is(buyerId).and("items.0").exists(true),
                new Update().set("items", List.of()));
    }

    private void updateItems(Criteria cart, Update update) {
        mongo.updateFirst(Query.query(cart), update.set("updatedAt", Instant.now()), Cart.class);
    }
}
