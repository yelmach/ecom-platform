package ecom.order_service.config;

import static org.assertj.core.api.Assertions.assertThat;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Set;

import ecom.order_service.cart.Cart;
import ecom.order_service.cart.CartItem;
import ecom.order_service.order.Order;
import ecom.order_service.order.OrderItem;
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
                    .containsEntry("name", "cart_buyer_unique")
                    .containsEntry("unique", true);
        });
        assertThat(indexes.resolveIndexFor(Order.class)).singleElement().satisfies(index -> {
            assertThat(index.getIndexKeys().keySet()).containsExactly("buyerId", "createdAt");
            assertThat(index.getIndexKeys()).containsEntry("buyerId", 1).containsEntry("createdAt", -1);
            assertThat(index.getIndexOptions()).containsEntry("name", "order_buyer_created_at");
        });
    }

    @Test
    void cartStoresStringReferencesAndInt32Quantity() {
        var converter = converter();
        var cart = new Cart(new ObjectId(), "buyer-1",
                List.of(new CartItem("507f1f77bcf86cd799439011", 2)), TIMESTAMP, TIMESTAMP);

        var bson = new Document();
        converter.write(cart, bson);

        assertThat(bson).containsEntry("_id", cart.id())
                .containsEntry("buyerId", cart.buyerId());
        var encoded = bson.toBsonDocument();
        assertThat(Instant.ofEpochMilli(encoded.getDateTime("createdAt").getValue())).isEqualTo(cart.createdAt());
        assertThat(Instant.ofEpochMilli(encoded.getDateTime("updatedAt").getValue())).isEqualTo(cart.updatedAt());
        assertThat(bson.getList("items", Document.class)).singleElement().satisfies(item ->
                assertThat(item).containsEntry("productId", cart.items().getFirst().productId())
                        .containsEntry("quantity", 2));
        assertThat(converter.read(Cart.class, bson)).isEqualTo(cart);
    }

    @Test
    void orderStoresItemSnapshotsAndDecimal128Amounts() {
        var converter = converter();
        var item = new OrderItem("product-1", "seller-1", "Keyboard", "keyboards", 2, new BigDecimal("19.99"));
        var order = new Order(new ObjectId(), "buyer-1", List.of(item), "PENDING", new BigDecimal("39.98"),
                "123 Main Street\nApartment 4", TIMESTAMP, TIMESTAMP);

        var bson = new Document();
        converter.write(order, bson);

        assertThat(bson).containsEntry("_id", order.id())
                .containsEntry("totalAmount", new Decimal128(order.totalAmount()))
                .containsEntry("deliveryAddress", order.deliveryAddress());
        assertThat(bson.getList("items", Document.class)).singleElement().satisfies(snapshot ->
                assertThat(snapshot).containsEntry("category", item.category())
                        .containsEntry("productName", item.productName())
                        .containsEntry("sellerId", item.sellerId())
                        .containsEntry("unitPrice", new Decimal128(item.unitPrice())));
        assertThat(converter.read(Order.class, bson)).isEqualTo(order);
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
