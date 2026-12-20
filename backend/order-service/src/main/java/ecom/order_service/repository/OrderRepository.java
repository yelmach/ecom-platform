package ecom.order_service.repository;

import java.util.List;

import org.bson.types.ObjectId;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;

import ecom.order_service.model.Order;

public interface OrderRepository extends MongoRepository<Order, ObjectId> {
    List<Order> findByBuyerIdAndCheckoutIdOrderByIdAsc(String buyerId, String checkoutId);

    Page<Order> findByBuyerId(String buyerId, Pageable pageable);

    @Query("{ 'items.sellerId': ?0, 'items': { '$not': { '$elemMatch': { 'sellerId': { '$ne': ?0 } } } } }")
    Page<Order> findBySellerId(String sellerId, Pageable pageable);
}
