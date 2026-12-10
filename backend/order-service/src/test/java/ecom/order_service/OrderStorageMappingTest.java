package ecom.order_service;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.Date;
import java.util.List;

import org.bson.Document;
import org.bson.types.Decimal128;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.convert.MappingMongoConverter;
import org.springframework.data.mongodb.core.convert.MongoCustomConversions;
import org.springframework.data.mongodb.core.convert.NoOpDbRefResolver;
import org.springframework.data.mongodb.core.index.MongoPersistentEntityIndexResolver;
import org.springframework.data.mongodb.core.mapping.MongoMappingContext;

import ecom.order_service.cart.models.Cart;
import ecom.order_service.cart.models.CartItem;
import ecom.order_service.order.Order;
import ecom.order_service.order.OrderItem;

class OrderStorageMappingTest {
    private static final Instant NOW = Instant.parse("2026-01-15T10:30:00Z");

    private final MongoMappingContext mappingContext = new MongoMappingContext();
    private final MappingMongoConverter converter = new MappingMongoConverter(
            NoOpDbRefResolver.INSTANCE, mappingContext);

    OrderStorageMappingTest() {
        var conversions = MongoCustomConversions.create(adapter -> {});
        mappingContext.setSimpleTypeHolder(conversions.getSimpleTypeHolder());
        converter.setCustomConversions(conversions);
        converter.afterPropertiesSet();
    }

    @Test
    void mapsCartStringIdToAnObjectIdAndPreservesProductReferences() {
        var id = new ObjectId();
        var cart = new Cart(id.toHexString(), "buyer-1", List.of(new CartItem("product-1", 2)), NOW, NOW);
        var document = new Document();
        converter.write(cart, document);

        assertThat(document.get("_id")).isEqualTo(id);
        assertThat(document.get("createdAt")).isEqualTo(Date.from(NOW));
        assertThat(document.getList("items", Document.class)).singleElement().satisfies(item -> {
            assertThat(item.get("productId")).isEqualTo("product-1");
            assertThat(item.get("quantity")).isEqualTo(2);
        });
        assertThat(document).doesNotContainKey("version");
        document.put("_class", "ecom.order_service.cart.Cart");
        assertThat(converter.read(Cart.class, document.append("version", 3L))).isEqualTo(cart);
    }

    @Test
    void storesOrderSnapshotPricesAsDecimal128AndDatesAsBsonDates() {
        var unitPrice = new BigDecimal("19.99");
        var total = new BigDecimal("39.98");
        var item = new OrderItem("product-1", "seller-1", "Keyboard", "keyboards", 2, unitPrice);
        var order = new Order(new ObjectId(), "buyer-1", List.of(item), "sample-status", total,
                "Apartment 2, Example Street", NOW, NOW);
        var document = new Document();
        converter.write(order, document);

        assertThat(document.get("totalAmount")).isEqualTo(new Decimal128(total));
        assertThat(document.get("updatedAt")).isEqualTo(Date.from(NOW));
        assertThat(document.getList("items", Document.class)).singleElement()
                .satisfies(snapshot -> assertThat(snapshot.get("unitPrice")).isEqualTo(new Decimal128(unitPrice)));
        assertThat(converter.read(Order.class, document)).isEqualTo(order);
    }

    @Test
    void declaresTheUniqueCartAndBuyerHistoryIndexes() {
        var resolver = new MongoPersistentEntityIndexResolver(mappingContext);

        assertThat(resolver.resolveIndexFor(Cart.class)).singleElement().satisfies(index -> {
            assertThat(index.getIndexKeys()).isEqualTo(new Document("buyerId", 1));
            assertThat(index.getIndexOptions().getBoolean("unique")).isTrue();
        });
        assertThat(resolver.resolveIndexFor(Order.class)).singleElement().satisfies(index ->
                assertThat(index.getIndexKeys()).isEqualTo(new Document("buyerId", 1).append("createdAt", -1)));
    }
}
