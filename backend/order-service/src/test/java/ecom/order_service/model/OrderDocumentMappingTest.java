package ecom.order_service.model;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;

import org.bson.Document;
import org.bson.types.Decimal128;
import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;
import org.springframework.data.mongodb.core.convert.MappingMongoConverter;
import org.springframework.data.mongodb.core.convert.MongoCustomConversions;
import org.springframework.data.mongodb.core.convert.NoOpDbRefResolver;
import org.springframework.data.mongodb.core.index.MongoPersistentEntityIndexResolver;
import org.springframework.data.mongodb.core.mapping.MongoMappingContext;

class OrderDocumentMappingTest {

    private static final Instant TIMESTAMP = Instant.parse("2026-01-01T12:00:00Z");

    @Test
    void mapsUniqueCartAndBuyerHistoryIndexes() {
        var indexes = new MongoPersistentEntityIndexResolver(converter().getMappingContext());

        assertThat(indexes.resolveIndexFor(Cart.class)).singleElement().satisfies(index -> {
            assertThat(index.getIndexKeys()).isEqualTo(new Document("buyerId", 1));
            assertThat(index.getIndexOptions())
                    .containsEntry("unique", true);
        });
        assertThat(indexes.resolveIndexFor(Order.class)).anySatisfy(index -> {
            assertThat(index.getIndexKeys().keySet()).containsExactly("buyerId", "createdAt");
            assertThat(index.getIndexKeys()).containsEntry("buyerId", 1).containsEntry("createdAt", -1);
            assertThat(index.getIndexOptions()).containsEntry("name", "order_buyer_created_at");
        });
        assertThat(indexes.resolveIndexFor(Order.class)).anySatisfy(index -> {
            assertThat(index.getIndexKeys().keySet()).containsExactly("buyerId", "checkoutId", "sellerId");
            assertThat(index.getIndexOptions()).containsEntry("unique", true).containsKey("partialFilterExpression");
        });
    }

    @Test
    void cartStoresStringReferencesAndInt32Quantity() {
        var converter = converter();
        var cart = new Cart(new ObjectId(), "buyer-1",
                List.of(new CartItem("507f1f77bcf86cd799439011", 2)), TIMESTAMP, TIMESTAMP);

        var bson = new Document();
        converter.write(cart, bson);

        assertThat(bson).containsEntry("_id", cart.getId())
                .containsEntry("buyerId", cart.getBuyerId());
        var encoded = bson.toBsonDocument();
        assertThat(Instant.ofEpochMilli(encoded.getDateTime("createdAt").getValue())).isEqualTo(cart.getCreatedAt());
        assertThat(Instant.ofEpochMilli(encoded.getDateTime("updatedAt").getValue())).isEqualTo(cart.getUpdatedAt());
        assertThat(bson.getList("items", Document.class)).singleElement().satisfies(item ->
                assertThat(item).containsEntry("productId", cart.getItems().getFirst().getProductId())
                        .containsEntry("quantity", 2));
        assertThat(converter.read(Cart.class, bson)).isEqualTo(cart);
        for (String legacyType : List.of("ecom.order_service.cart.Cart", "ecom.order_service.models.Cart")) {
            var legacy = new Document(bson).append("_class", legacyType);
            assertThat(converter.read(Cart.class, legacy)).isEqualTo(cart);
        }
    }

    @Test
    void orderStoresItemSnapshotsAndDecimal128Amounts() {
        var converter = converter();
        var item = new OrderItem("product-1", "seller-1", "Keyboard", "keyboards", 2, new BigDecimal("19.99"));
        var order = new Order();
        order.id = new ObjectId();
        order.buyerId = "buyer-1";
        order.items = List.of(item);
        order.status = OrderStatus.PENDING;
        order.totalAmount = new BigDecimal("39.98");
        order.deliveryAddress = "123 Main Street\nApartment 4";
        order.createdAt = TIMESTAMP;
        order.updatedAt = TIMESTAMP;

        var bson = new Document();
        converter.write(order, bson);

        assertThat(bson).containsEntry("_id", order.id)
                .containsEntry("totalAmount", new Decimal128(order.totalAmount))
                .containsEntry("deliveryAddress", order.deliveryAddress);
        assertThat(bson.getList("items", Document.class)).singleElement().satisfies(snapshot ->
                assertThat(snapshot).containsEntry("category", item.getCategory())
                        .containsEntry("productName", item.getProductName())
                        .containsEntry("sellerId", item.getSellerId())
                        .containsEntry("unitPrice", new Decimal128(item.getUnitPrice())));
        assertThat(converter.read(Order.class, bson)).usingRecursiveComparison().isEqualTo(order);
        for (String legacyType : List.of("ecom.order_service.order.Order", "ecom.order_service.models.Order")) {
            var legacy = new Document(bson).append("_class", legacyType);
            assertThat(converter.read(Order.class, legacy)).usingRecursiveComparison().isEqualTo(order);
        }
    }

    @Test
    void newSellerOrderPersistsTheInitialTimelineEntry() {
        var converter = converter();
        var item = new OrderItem("product-1", "seller-1", "Keyboard", "keyboards", 2, new BigDecimal("19.99"));
        Order order = Order.pending("buyer-1", "checkout-1", "seller-1", List.of(item), "42 Market Street", TIMESTAMP);
        var bson = new Document();

        converter.write(order, bson);

        assertThat(bson).containsEntry("checkoutId", "checkout-1").containsEntry("status", "PENDING");
        assertThat(bson.getList("statusTimeline", Document.class)).singleElement().satisfies(entry -> {
            assertThat(entry).containsEntry("status", "PENDING").containsEntry("actorId", "buyer-1");
            assertThat(entry.getDate("timestamp").toInstant()).isEqualTo(TIMESTAMP);
        });
        assertThat(converter.read(Order.class, bson).getStatusTimeline()).isEqualTo(order.getStatusTimeline());
    }

    private MappingMongoConverter converter() {
        var conversions = MongoCustomConversions.create(adapter -> {});
        var context = new MongoMappingContext();
        context.setSimpleTypeHolder(conversions.getSimpleTypeHolder());
        context.setInitialEntitySet(Set.of(Cart.class, Order.class));
        context.afterPropertiesSet();

        var converter = new MappingMongoConverter(NoOpDbRefResolver.INSTANCE, context);
        converter.setCustomConversions(conversions);
        converter.afterPropertiesSet();
        return converter;
    }
}
