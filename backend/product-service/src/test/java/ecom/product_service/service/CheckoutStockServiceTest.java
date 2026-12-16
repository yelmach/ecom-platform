package ecom.product_service.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

import java.util.Map;
import java.util.UUID;

import org.bson.Document;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;

import com.mongodb.client.result.UpdateResult;

import ecom.product_service.model.Product;
import ecom.product_service.model.Product.CheckoutStock;

class CheckoutStockServiceTest {
    private static final UUID OPERATION = UUID.fromString("f8cf44a9-0889-4d68-8422-79070bee417b");
    private static final String PRODUCT_ID = "keyboard";
    private static final String MARKER = "checkoutStock." + OPERATION;
    private static final UpdateResult MATCHED = UpdateResult.acknowledged(1, 1L, null);
    private static final UpdateResult NOT_MATCHED = UpdateResult.acknowledged(0, 0L, null);

    private final MongoOperations mongo = mock(MongoOperations.class);
    private final CheckoutStockService stock = new CheckoutStockService(mongo);

    @Test
    void checksStockAndRecordsTheDeductionInTheSameWrite() {
        when(mongo.updateFirst(any(Query.class), any(Update.class), eq(Product.class))).thenReturn(MATCHED);

        assertThat(stock.deduct(PRODUCT_ID, OPERATION, 2)).isTrue();

        var query = ArgumentCaptor.forClass(Query.class);
        var update = ArgumentCaptor.forClass(Update.class);
        verify(mongo).updateFirst(query.capture(), update.capture(), eq(Product.class));
        assertThat(query.getValue().getQueryObject()).containsEntry("quantity", new Document("$gte", 2))
                .containsEntry(MARKER, new Document("$exists", false));
        assertThat(update.getValue().getUpdateObject())
                .containsEntry("$inc", new Document("quantity", -2))
                .containsEntry("$set", new Document(MARKER, new CheckoutStock(2, false)));
    }

    @Test
    void acceptsAnAlreadyRecordedDeductionAndRejectsAnUnfulfilledRequest() {
        when(mongo.updateFirst(any(Query.class), any(Update.class), eq(Product.class))).thenReturn(NOT_MATCHED);
        when(mongo.findById(PRODUCT_ID, Product.class))
                .thenReturn(productWithMarker(false), productWithMarker(true));

        assertThat(stock.deduct(PRODUCT_ID, OPERATION, 2)).isTrue();
        assertThat(stock.deduct(PRODUCT_ID, OPERATION, 2)).isFalse();
    }

    @Test
    void restoresOnlyAnExistingDeductionAndAcceptsARepeatRestore() {
        when(mongo.updateFirst(any(Query.class), any(Update.class), eq(Product.class)))
                .thenReturn(NOT_MATCHED, MATCHED, NOT_MATCHED, NOT_MATCHED);
        when(mongo.findById(PRODUCT_ID, Product.class)).thenReturn(productWithMarker(true));

        stock.restore(PRODUCT_ID, OPERATION, 2);
        stock.restore(PRODUCT_ID, OPERATION, 2);

        var query = ArgumentCaptor.forClass(Query.class);
        var update = ArgumentCaptor.forClass(Update.class);
        verify(mongo, times(4)).updateFirst(query.capture(), update.capture(), eq(Product.class));
        assertThat(query.getAllValues().get(1).getQueryObject()).containsEntry(MARKER + ".restored", false);
        assertThat(update.getAllValues().get(1).getUpdateObject())
                .containsEntry("$inc", new Document("quantity", 2))
                .containsEntry("$set", new Document(MARKER, new CheckoutStock(2, true)));
    }

    private Product productWithMarker(boolean restored) {
        return Product.builder().id(PRODUCT_ID).checkoutStock(Map.of(OPERATION.toString(),
                new CheckoutStock(2, restored))).build();
    }
}
