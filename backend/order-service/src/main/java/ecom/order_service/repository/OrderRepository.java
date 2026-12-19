package ecom.order_service.repository;

import java.util.List;

import org.bson.types.ObjectId;
import org.springframework.data.mongodb.repository.MongoRepository;

import ecom.order_service.model.Order;

public interface OrderRepository extends MongoRepository<Order, ObjectId> {
    List<Order> findByBuyerIdAndCheckoutIdOrderByIdAsc(String buyerId, String checkoutId);
}
