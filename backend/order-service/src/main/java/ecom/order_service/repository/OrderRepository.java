package ecom.order_service.repository;

import java.util.List;

import org.bson.Document;
import org.bson.types.ObjectId;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;

import ecom.order_service.model.Order;

public interface OrderRepository extends MongoRepository<Order, ObjectId> {
    List<Order> findByBuyerIdAndCheckoutIdOrderByIdAsc(String buyerId, String checkoutId);

    @Query("?0")
    Page<Order> findOrdersByFilters(Document filters, Pageable pageable);
}
