package ecom.order_service.repository;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;

import java.time.Instant;
import java.util.List;

import org.bson.Document;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Repository;

import ecom.order_service.model.Cart;
import ecom.order_service.model.CartItem;
import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class CartRepository {

    private static final int MAX_ADD_ATTEMPTS = 5;
    private static final String BUYER_ID = "buyerId";
    private static final String ITEMS = "items";
    private static final String CHECKOUT = "checkout";
    private static final String PRODUCT_ID = "productId";
    private static final String ITEM_PRODUCT_ID = "items.productId";
    private static final String MATCHED_QUANTITY = "items.$.quantity";
    private static final String UPDATED_AT = "updatedAt";
    private static final String QUANTITY = "quantity";

    private final MongoOperations mongo;

    public enum AddResult {
        ADDED, INSUFFICIENT_STOCK, CONCURRENT_CHANGE
    }

    public Cart find(String buyerId) {
        return mongo.findOne(query(where(BUYER_ID).is(buyerId)), Cart.class);
    }

    public AddResult addItem(String buyerId, CartItem item, int available, Instant now) {
        CartItem newLine = CartItem.edited(item.getProductId(), item.getQuantity());
        int quantityRequested = item.getQuantity();
        if (quantityRequested > available) {
            return AddResult.INSUFFICIENT_STOCK;
        }
        int quantityLimitToAdd = available - quantityRequested;
        var eligible = query(where(BUYER_ID).is(buyerId).and(ITEMS)
                .elemMatch(where(PRODUCT_ID).is(item.getProductId()).and(QUANTITY).lte(quantityLimitToAdd)));
        var increment = new Update().inc(MATCHED_QUANTITY, quantityRequested)
                .set("items.$.revision", newLine.getRevision()).set(UPDATED_AT, now);
        var insufficient = query(where(BUYER_ID).is(buyerId).and(ITEMS)
                .elemMatch(where(PRODUCT_ID).is(item.getProductId()).and(QUANTITY).gt(quantityLimitToAdd)));

        for (int attempt = 0; attempt < MAX_ADD_ATTEMPTS; attempt++) {
            if (mongo.updateFirst(eligible, increment, Cart.class).getMatchedCount() == 1
                    || insertItem(buyerId, newLine, now)) {
                return AddResult.ADDED;
            }

            // An item may have appeared after the increment failed. Retry if it still fits.
            if (mongo.exists(insufficient, Cart.class)) {
                return AddResult.INSUFFICIENT_STOCK;
            }
        }
        return AddResult.CONCURRENT_CHANGE;
    }

    private boolean insertItem(String buyerId, CartItem item, Instant now) {
        var missingItem = query(where(BUYER_ID).is(buyerId).and(ITEM_PRODUCT_ID).ne(item.getProductId()));
        var prepend = new Update().setOnInsert("createdAt", now).set(UPDATED_AT, now)
                .push(ITEMS).atPosition(0).each(item);
        try {
            mongo.upsert(missingItem, prepend, Cart.class);
            return true;
        } catch (DuplicateKeyException ex) {
            // The buyer already has this line, or another request just created the cart.
            return false;
        }
    }

    public boolean containsItem(String buyerId, String productId) {
        return mongo.exists(query(where(BUYER_ID).is(buyerId).and(ITEM_PRODUCT_ID).is(productId)), Cart.class);
    }

    public boolean setItemQuantity(String buyerId, String productId, int quantity, Instant now) {
        var matchingItem = query(where(BUYER_ID).is(buyerId).and(ITEM_PRODUCT_ID).is(productId));
        var update = new Update().set(MATCHED_QUANTITY, quantity)
                .set("items.$.revision", CartItem.edited(productId, quantity).getRevision()).set(UPDATED_AT, now);
        return mongo.updateFirst(matchingItem, update, Cart.class).getMatchedCount() == 1;
    }

    public void removeItem(String buyerId, String productId, Instant now) {
        var matchingItem = query(where(BUYER_ID).is(buyerId).and(ITEM_PRODUCT_ID).is(productId));
        var remove = new Update().pull(ITEMS, new Document(PRODUCT_ID, productId)).set(UPDATED_AT, now);
        mongo.updateFirst(matchingItem, remove, Cart.class);
    }

    public void clearCart(String buyerId, Instant now) {
        var empty = new Update().set(ITEMS, List.of()).set(UPDATED_AT, now);
        mongo.updateFirst(query(where(BUYER_ID).is(buyerId)), empty, Cart.class);
    }

    public boolean checkoutInProgress(String buyerId) {
        return mongo.exists(query(where(BUYER_ID).is(buyerId).and(CHECKOUT).ne(null)), Cart.class);
    }

    public boolean claim(Cart cart, String operationId) {
        var available = query(where(BUYER_ID).is(cart.getBuyerId()).and(ITEMS).is(cart.getItems())
                .and(CHECKOUT).is(null));
        return mongo.updateFirst(available, new Update().set(CHECKOUT, operationId), Cart.class)
                .getMatchedCount() == 1;
    }

    public boolean finish(String buyerId, String operationId, List<CartItem> purchased, Instant now) {
        var claimed = query(where(BUYER_ID).is(buyerId).and(CHECKOUT).is(operationId));
        // Match the reviewed revision so edits made during checkout stay in the cart.
        var matchingItems = purchased.stream()
                .map(item -> new Document(PRODUCT_ID, item.getProductId()).append(QUANTITY, item.getQuantity())
                        .append("revision", item.getRevision()))
                .toList();
        var update = new Update().pull(ITEMS, new Document("$or", matchingItems))
                .set(UPDATED_AT, now).unset(CHECKOUT);
        return mongo.updateFirst(claimed, update, Cart.class).getMatchedCount() == 1;
    }

    public void release(String buyerId, String operationId) {
        var claimed = query(where(BUYER_ID).is(buyerId).and(CHECKOUT).is(operationId));
        mongo.updateFirst(claimed, new Update().unset(CHECKOUT), Cart.class);
    }
}
