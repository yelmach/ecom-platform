package ecom.order_service.repository;

import static org.springframework.data.mongodb.core.query.Criteria.where;
import static org.springframework.data.mongodb.core.query.Query.query;

import java.util.List;

import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.MongoOperations;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.stereotype.Repository;

import ecom.order_service.model.Order;
import lombok.RequiredArgsConstructor;

@Repository
@RequiredArgsConstructor
public class OrderRepository {
    private final MongoOperations mongo;

    public List<Order> findCheckout(String buyerId, String checkoutId) {
        return mongo.find(checkout(buyerId, checkoutId).with(Sort.by("sellerId")), Order.class);
    }

    public Order saveSellerOrder(Order order) {
        return mongo.insert(order);
    }

    public void removeCheckoutOrders(String buyerId, String checkoutId) {
        mongo.remove(checkout(buyerId, checkoutId), Order.class);
    }

    private Query checkout(String buyerId, String checkoutId) {
        return query(where("buyerId").is(buyerId).and("checkoutId").is(checkoutId));
    }
}
