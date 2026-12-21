package ecom.order_service.repository;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.time.Instant;
import java.util.List;

import org.bson.Document;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import org.mockito.ArgumentCaptor;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import com.mongodb.client.result.UpdateResult;

import ecom.order_service.model.Cart;
import ecom.order_service.model.CartItem;
import ecom.order_service.repository.CartRepository.AddResult;

class CartRepositoryTest {

    private static final String BUYER = "buyer-1";
    private static final String PRODUCT = "keyboard";
    private static final Instant NOW = Instant.EPOCH;
    private static final CartItem REQUESTED_ITEM = new CartItem(PRODUCT, 2);
    private static final UpdateResult MATCHED = UpdateResult.acknowledged(1, 1L, null);
    private static final UpdateResult NOT_MATCHED = UpdateResult.acknowledged(0, 0L, null);

    private final MongoOperations mongo = mock(MongoOperations.class);
    private final CartRepository repository = new CartRepository(mongo);

    @Test
    void replacesRedoLinesOnlyIfTheOriginalCartStillMatches() {
        var snapshot = new Cart(new ObjectId(), BUYER, List.of(new CartItem(PRODUCT, 1)), NOW, NOW);
        var replacement = List.of(new CartItem(PRODUCT, 3, "new-revision"), new CartItem("mouse", 1, "mouse-revision"));
        when(mongo.updateFirst(any(Query.class), any(Update.class), eq(Cart.class))).thenReturn(NOT_MATCHED);

        assertThat(repository.saveRedoItems(BUYER, snapshot, replacement, NOW)).isFalse();

        var filter = ArgumentCaptor.forClass(Query.class);
        var update = ArgumentCaptor.forClass(Update.class);
        verify(mongo).updateFirst(filter.capture(), update.capture(), eq(Cart.class));
        var original = new Document("productId", PRODUCT).append("quantity", 1).append("revision", null);
        assertThat(filter.getValue().getQueryObject()).containsEntry("buyerId", BUYER)
                .containsEntry("id", snapshot.getId())
                .containsEntry("items", new Document("$size", 1)
                        .append("$all", List.of(new Document("$elemMatch", original))));
        assertThat(update.getValue().getUpdateObject().get("$set", Document.class)).containsEntry("items", replacement);
        verify(mongo, never()).insert(any(Cart.class));
    }

    @Test
    void createsACartWithAllRedoItemsWhenNoCartExists() {
        var items = List.of(new CartItem(PRODUCT, 2, "keyboard-revision"),
                new CartItem("mouse", 1, "mouse-revision"));

        assertThat(repository.saveRedoItems(BUYER, null, items, NOW)).isTrue();

        verify(mongo).insert(new Cart(null, BUYER, items, NOW, NOW));
        verify(mongo, never()).updateFirst(any(Query.class), any(Update.class), eq(Cart.class));
    }

    @Test
    void returnsAConflictIfAnotherRequestAlreadyCreatedTheCart() {
        when(mongo.insert(any(Cart.class))).thenThrow(new DuplicateKeyException("Cart already exists"));

        assertThat(repository.saveRedoItems(BUYER, null, List.of(REQUESTED_ITEM), NOW)).isFalse();

        verify(mongo, never()).updateFirst(any(Query.class), any(Update.class), eq(Cart.class));
    }

    @Test
    void addsRedoItemsToAnExistingEmptyCart() {
        var snapshot = new Cart(new ObjectId(), BUYER, List.of(), NOW, NOW);
        when(mongo.updateFirst(any(Query.class), any(Update.class), eq(Cart.class))).thenReturn(MATCHED);

        assertThat(repository.saveRedoItems(BUYER, snapshot, List.of(REQUESTED_ITEM), NOW)).isTrue();

        var filter = ArgumentCaptor.forClass(Query.class);
        verify(mongo).updateFirst(filter.capture(), any(Update.class), eq(Cart.class));
        assertThat(filter.getValue().getQueryObject()).containsEntry("items", new Document("$size", 0));
    }

    @Test
    void incrementsOnlyTheMatchingItemIfTheTotalFitsAvailableStock() {
        when(mongo.updateFirst(any(Query.class), any(Update.class), eq(Cart.class))).thenReturn(MATCHED);

        assertThat(repository.addItem(BUYER, REQUESTED_ITEM, 7, NOW)).isEqualTo(AddResult.ADDED);

        var filter = ArgumentCaptor.forClass(Query.class);
        var update = ArgumentCaptor.forClass(Update.class);
        verify(mongo).updateFirst(filter.capture(), update.capture(), eq(Cart.class));
        assertThat(filter.getValue().getQueryObject())
                .isEqualTo(new Document("buyerId", BUYER).append("items", new Document("$elemMatch",
                        new Document("productId", PRODUCT).append("quantity", new Document("$lte", 5)))));
        var write = update.getValue().getUpdateObject();
        assertThat(write).containsEntry("$inc", new Document("items.$.quantity", 2));
        assertThat(write.get("$set", Document.class)).containsEntry("updatedAt", NOW);
        assertThat(write.get("$set", Document.class).getString("items.$.revision")).isNotBlank();
        verify(mongo, never()).upsert(any(Query.class), any(Update.class), eq(Cart.class));
    }

    @Test
    void prependsAnAbsentItemAndSetsCreationTimeOnlyWhenCreatingTheCart() {
        when(mongo.updateFirst(any(Query.class), any(Update.class), eq(Cart.class))).thenReturn(NOT_MATCHED);
        when(mongo.upsert(any(Query.class), any(Update.class), eq(Cart.class))).thenReturn(MATCHED);

        assertThat(repository.addItem(BUYER, REQUESTED_ITEM, 7, NOW)).isEqualTo(AddResult.ADDED);

        var filter = ArgumentCaptor.forClass(Query.class);
        var update = ArgumentCaptor.forClass(Update.class);
        verify(mongo).upsert(filter.capture(), update.capture(), eq(Cart.class));
        assertThat(filter.getValue().getQueryObject())
                .isEqualTo(new Document("buyerId", BUYER)
                        .append("items.productId", new Document("$ne", PRODUCT)));
        var write = update.getValue().getUpdateObject();
        assertThat(write).containsEntry("$setOnInsert", new Document("createdAt", NOW))
                .containsEntry("$set", new Document("updatedAt", NOW));
        var push = write.get("$push", Document.class).get("items", Update.Modifiers.class);
        assertThat(push.getModifiers()).anySatisfy(modifier -> {
            assertThat(modifier.getKey()).isEqualTo("$position");
            assertThat(modifier.getValue()).isEqualTo(0);
        });
    }

    @Test
    void retriesTheIncrementWhenAnotherRequestInsertsTheItemFirst() {
        when(mongo.updateFirst(any(Query.class), any(Update.class), eq(Cart.class)))
                .thenReturn(NOT_MATCHED, MATCHED);
        when(mongo.upsert(any(Query.class), any(Update.class), eq(Cart.class)))
                .thenThrow(new DuplicateKeyException("Cart was created concurrently"));

        assertThat(repository.addItem(BUYER, REQUESTED_ITEM, 7, NOW)).isEqualTo(AddResult.ADDED);

        verify(mongo, times(2)).updateFirst(any(Query.class), any(Update.class), eq(Cart.class));
        verify(mongo).upsert(any(Query.class), any(Update.class), eq(Cart.class));
    }

    @Test
    void reportsInsufficientStockWhenTheStoredQuantityIsAboveTheLimit() {
        when(mongo.updateFirst(any(Query.class), any(Update.class), eq(Cart.class))).thenReturn(NOT_MATCHED);
        when(mongo.upsert(any(Query.class), any(Update.class), eq(Cart.class)))
                .thenThrow(new DuplicateKeyException("Cart already exists"));
        when(mongo.exists(any(Query.class), eq(Cart.class))).thenReturn(true);

        assertThat(repository.addItem(BUYER, REQUESTED_ITEM, 7, NOW)).isEqualTo(AddResult.INSUFFICIENT_STOCK);

        var filter = ArgumentCaptor.forClass(Query.class);
        verify(mongo).exists(filter.capture(), eq(Cart.class));
        assertThat(filter.getValue().getQueryObject())
                .isEqualTo(new Document("buyerId", BUYER).append("items", new Document("$elemMatch",
                        new Document("productId", PRODUCT).append("quantity", new Document("$gt", 5)))));
        verify(mongo).updateFirst(any(Query.class), any(Update.class), eq(Cart.class));
    }

    @Test
    void reportsAConcurrentChangeAfterExhaustingRetries() {
        when(mongo.updateFirst(any(Query.class), any(Update.class), eq(Cart.class))).thenReturn(NOT_MATCHED);
        when(mongo.upsert(any(Query.class), any(Update.class), eq(Cart.class)))
                .thenThrow(new DuplicateKeyException("Cart changed concurrently"));

        assertThat(repository.addItem(BUYER, REQUESTED_ITEM, 7, NOW)).isEqualTo(AddResult.CONCURRENT_CHANGE);

        verify(mongo, times(5)).updateFirst(any(Query.class), any(Update.class), eq(Cart.class));
    }

    @ParameterizedTest
    @ValueSource(booleans = {true, false})
    void setsTheQuantityAndReportsWhetherTheLineMatched(boolean matched) {
        when(mongo.updateFirst(any(Query.class), any(Update.class), eq(Cart.class)))
                .thenReturn(matched ? MATCHED : NOT_MATCHED);

        assertThat(repository.setItemQuantity(BUYER, PRODUCT, 3, NOW)).isEqualTo(matched);

        var filter = ArgumentCaptor.forClass(Query.class);
        var update = ArgumentCaptor.forClass(Update.class);
        verify(mongo).updateFirst(filter.capture(), update.capture(), eq(Cart.class));
        assertThat(filter.getValue().getQueryObject())
                .isEqualTo(new Document("buyerId", BUYER).append("items.productId", PRODUCT));
        var changes = update.getValue().getUpdateObject().get("$set", Document.class);
        assertThat(changes).containsEntry("items.$.quantity", 3).containsEntry("updatedAt", NOW);
        assertThat(changes.getString("items.$.revision")).isNotBlank();
    }

    @Test
    void removesOnlyTheRequestedLineFromTheBuyersCart() {
        repository.removeItem(BUYER, PRODUCT, NOW);

        var filter = ArgumentCaptor.forClass(Query.class);
        var update = ArgumentCaptor.forClass(Update.class);
        verify(mongo).updateFirst(filter.capture(), update.capture(), eq(Cart.class));
        assertThat(filter.getValue().getQueryObject())
                .isEqualTo(new Document("buyerId", BUYER).append("items.productId", PRODUCT));
        assertThat(update.getValue().getUpdateObject())
                .isEqualTo(new Document("$pull", new Document("items", new Document("productId", PRODUCT)))
                        .append("$set", new Document("updatedAt", NOW)));
    }

    @Test
    void removesOnlyPurchasedLinesWithTheValidatedQuantityAndRevision() {
        repository.removePurchasedItems(BUYER, List.of(
                new CartItem(PRODUCT, 2, "verified-revision"), new CartItem("legacy", 1)), NOW);

        var filter = ArgumentCaptor.forClass(Query.class);
        var update = ArgumentCaptor.forClass(Update.class);
        verify(mongo).updateFirst(filter.capture(), update.capture(), eq(Cart.class));
        assertThat(filter.getValue().getQueryObject()).isEqualTo(new Document("buyerId", BUYER));
        assertThat(update.getValue().getUpdateObject()).containsEntry("$pull", new Document("items",
                new Document("$or", List.of(
                        new Document("productId", PRODUCT).append("quantity", 2).append("revision", "verified-revision"),
                        new Document("productId", "legacy").append("quantity", 1).append("revision", null)))));
    }

    @Test
    void clearsTheItemsFromOnlyTheBuyersCart() {
        repository.clearCart(BUYER, NOW);

        var filter = ArgumentCaptor.forClass(Query.class);
        var update = ArgumentCaptor.forClass(Update.class);
        verify(mongo).updateFirst(filter.capture(), update.capture(), eq(Cart.class));
        assertThat(filter.getValue().getQueryObject()).isEqualTo(new Document("buyerId", BUYER));
        assertThat(update.getValue().getUpdateObject())
                .isEqualTo(new Document("$set", new Document("items", List.of()).append("updatedAt", NOW)));
    }

    @Test
    void readsTheBuyersCartAndChecksThatTheLineBelongsToTheBuyer() {
        var cart = new Cart(null, BUYER, List.of(REQUESTED_ITEM), NOW, NOW);
        when(mongo.findOne(any(Query.class), eq(Cart.class))).thenReturn(cart);
        when(mongo.exists(any(Query.class), eq(Cart.class))).thenReturn(true);

        assertThat(repository.find(BUYER)).isSameAs(cart);
        assertThat(repository.containsItem(BUYER, PRODUCT)).isTrue();

        var cartFilter = ArgumentCaptor.forClass(Query.class);
        var itemFilter = ArgumentCaptor.forClass(Query.class);
        verify(mongo).findOne(cartFilter.capture(), eq(Cart.class));
        verify(mongo).exists(itemFilter.capture(), eq(Cart.class));
        assertThat(cartFilter.getValue().getQueryObject()).isEqualTo(new Document("buyerId", BUYER));
        assertThat(itemFilter.getValue().getQueryObject())
                .isEqualTo(new Document("buyerId", BUYER).append("items.productId", PRODUCT));
    }
}
