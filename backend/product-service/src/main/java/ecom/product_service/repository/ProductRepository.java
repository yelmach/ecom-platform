package ecom.product_service.repository;

import org.bson.Document;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.Pageable;
import org.springframework.data.mongodb.repository.MongoRepository;
import org.springframework.data.mongodb.repository.Query;
import org.springframework.stereotype.Repository;

import ecom.product_service.model.Product;

@Repository
public interface ProductRepository extends MongoRepository<Product, String> {
    Page<Product> findBySellerId(String sellerId, Pageable pageable);

    @Query("?0")
    Page<Product> searchProducts(Document filters, Pageable pageable);
}
