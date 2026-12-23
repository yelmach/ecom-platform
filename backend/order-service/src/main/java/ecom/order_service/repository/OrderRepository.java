package ecom.order_service.repository;

import java.util.List;
import java.util.Optional;

import org.bson.Document;
import org.bson.types.ObjectId;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;
import org.springframework.data.mongodb.repository.Update;

import ecom.order_service.model.Order;
import ecom.order_service.model.OrderStatus;

public interface OrderRepository extends MongoRepository<Order, ObjectId> {
    List<Order> findByBuyerIdAndCheckoutIdOrderByIdAsc(String buyerId, String checkoutId);

    Optional<Order> findByIdAndBuyerId(ObjectId id, String buyerId);

    List<Order> findByBuyerIdAndStatusOrderByCreatedAtDescIdDesc(String buyerId, OrderStatus status);

    List<Order> findByItemsSellerIdAndStatusOrderByCreatedAtDescIdDesc(String sellerId, OrderStatus status);

    @Query("{ '_id': ?0, 'buyerId': ?1, 'status': ?2 }")
    @Update("{ '$set': { 'hiddenFromBuyer': true } }")
    void hideFromBuyerHistory(ObjectId orderId, String buyerId, OrderStatus status);

    @Query("?0")
    Page<Order> findOrdersByFilters(Document filters, Pageable pageable);
}
