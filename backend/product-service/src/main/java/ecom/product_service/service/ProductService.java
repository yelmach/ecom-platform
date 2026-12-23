package ecom.product_service.service;

import java.time.Instant;
import java.util.ArrayList;
import java.util.List;

import org.bson.Document;
import org.springframework.dao.DataAccessException;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.domain.Pageable;
import org.springframework.data.domain.Sort;
import org.springframework.data.mongodb.core.FindAndModifyOptions;
import org.springframework.data.mongodb.core.MongoTemplate;
import org.springframework.data.mongodb.core.query.Criteria;
import org.springframework.data.mongodb.core.query.Query;
import org.springframework.data.mongodb.core.query.Update;
import org.springframework.stereotype.Service;
import org.springframework.web.server.ResponseStatusException;
import org.springframework.http.HttpStatus;

import ecom.product_service.dto.request.ChangeStockRequest.Item;
import ecom.product_service.dto.request.ProductRequest;
import ecom.product_service.dto.request.ProductSearch;
import ecom.product_service.dto.request.ProductUpdateRequest;
import ecom.product_service.dto.response.ProductResponse;
import ecom.product_service.event.ProductEventProducer;
import ecom.product_service.exception.ProductNotFoundException;
import ecom.product_service.exception.ProductOwnershipException;
import ecom.product_service.model.Product;
import ecom.product_service.repository.ProductRepository;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class ProductService {

    private final ProductRepository productRepository;
    private final MediaValidationService mediaValidationService;
    private final MongoTemplate mongoTemplate;
    private final ProductEventProducer productEventProducer;

    public Page<ProductResponse> getProducts(ProductSearch search) {
        Document filters = new Document();

        if (search.titlePattern() != null) {
            filters.append("name", new Document("$regex", search.titlePattern())
                    .append("$options", "i"));
        }

        if (search.category() != null) {
            filters.append("category", search.category().id());
        }

        Document price = new Document();
        if (search.minPrice() != null) {
            price.append("$gte", search.minPrice());
        }
        if (search.maxPrice() != null) {
            price.append("$lte", search.maxPrice());
        }
        if (!price.isEmpty()) {
            filters.append("price", price);
        }

        return productRepository.searchProducts(filters, search.pageable())
                .map(ProductResponse::fromEntity);
    }

    public Page<ProductResponse> getProductsBySeller(String sellerId, int page, int size) {
        Pageable pageable = PageRequest.of(page, size, Sort.by(Sort.Direction.DESC, "createdAt"));
        Page<Product> products = productRepository.findBySellerId(sellerId, pageable);

        return products.map(ProductResponse::fromEntity);
    }

    public ProductResponse getProductById(String id) {
        return ProductResponse.fromEntity(findByIdOrThrow(id));
    }

    public List<ProductResponse> findProductsByIds(List<String> productIds) {
        return productRepository.findAllById(productIds).stream()
                .map(ProductResponse::fromEntity)
                .toList();
    }

    public void deductStock(List<Item> items) {
        List<Item> deducted = new ArrayList<>();
        for (Item item : items) {
            try {
                if (!deductItem(item)) {
                    restoreStock(deducted);
                    throw new ResponseStatusException(HttpStatus.CONFLICT, stockConflictMessage(item));
                }
            } catch (DataAccessException ex) {
                throw stockUpdateUnavailable(ex);
            }
            deducted.add(item);
        }
    }

    private boolean deductItem(Item item) {
        Query query = Query.query(Criteria.where("id").is(item.productId()).and("quantity").gte(item.quantity()));
        Update deduction = new Update().inc("quantity", -item.quantity()).set("updatedAt", Instant.now());
        return mongoTemplate.updateFirst(query, deduction, Product.class).getMatchedCount() == 1;
    }

    private String stockConflictMessage(Item item) {
        return productRepository.findById(item.productId())
                .map(product -> product.getName() + " — "
                        + stockConflictMessage(product.getQuantity(), item.quantity()))
                .orElse("A selected product was removed from the catalog.");
    }

    public void restoreStock(List<Item> items) {
        restoreStock(items, null);
    }

    public void restoreStock(List<Item> items, String orderId) {
        DataAccessException restoreFailure = null;

        for (Item item : items) {
            Criteria criteria = Criteria.where("id").is(item.productId());
            Update restoration = new Update().inc("quantity", item.quantity()).set("updatedAt", Instant.now());

            if (orderId != null) {
                criteria.and("restoredOrderIds").ne(orderId);
                restoration.addToSet("restoredOrderIds", orderId);
            }

            try {
                mongoTemplate.updateFirst(Query.query(criteria), restoration, Product.class);
            } catch (DataAccessException ex) {
                restoreFailure = ex;
            }
        }

        if (restoreFailure != null) {
            throw stockUpdateUnavailable(restoreFailure);
        }
    }

    private static ResponseStatusException stockUpdateUnavailable(DataAccessException ex) {
        return new ResponseStatusException(HttpStatus.SERVICE_UNAVAILABLE, "Stock update could not be confirmed.", ex);
    }

    private static String stockConflictMessage(Integer available, int requested) {
        if (available == null || available <= 0) {
            return "This product is out of stock.";
        }
        if (available < requested) {
            return "Only %d in stock.".formatted(available);
        }
        return "Stock changed during checkout. Review your cart and confirm again.";
    }

    public ProductResponse createProduct(ProductRequest request, String sellerId) {
        if (request.getMediaIds() != null && !request.getMediaIds().isEmpty()) {
            throw new ResponseStatusException(
                    HttpStatus.BAD_REQUEST,
                    "mediaIds must be empty when creating a product");
        }

        Product product = Product.builder()
                .name(request.getName())
                .description(request.getDescription())
                .category(request.getCategory().id())
                .price(request.getPrice())
                .quantity(request.getQuantity())
                .mediaIds(new ArrayList<>())
                .sellerId(sellerId)
                .build();

        return ProductResponse.fromEntity(productRepository.save(product));
    }

    public ProductResponse updateProduct(String id, ProductUpdateRequest request, String sellerId) {
        Product existingProduct = findByIdOrThrow(id);
        checkOwnership(existingProduct, sellerId);

        Update update = new Update().set("updatedAt", Instant.now());
        List<String> removedMediaIds = List.of();

        if (request.getName() != null) {
            update.set("name", request.getName());
        }
        if (request.getDescription() != null) {
            update.set("description", request.getDescription());
        }
        if (request.getCategory() != null) {
            update.set("category", request.getCategory().id());
        }
        if (request.getPrice() != null) {
            update.set("price", request.getPrice());
        }
        if (request.getQuantity() != null) {
            update.set("quantity", request.getQuantity());
        }
        if (request.getMediaIds() != null) {
            mediaValidationService.validateProductMediaReferences(id, request.getMediaIds());
            removedMediaIds = existingProduct.getMediaIds().stream()
                    .filter(mediaId -> !request.getMediaIds().contains(mediaId))
                    .distinct()
                    .toList();
            update.set("mediaIds", request.getMediaIds());
        }

        Query query = Query.query(Criteria.where("id").is(id));

        Product saved = mongoTemplate.findAndModify(query, update,
                FindAndModifyOptions.options().returnNew(true), Product.class);

        if (saved == null) {
            throw new ProductNotFoundException(id);
        }

        if (!removedMediaIds.isEmpty()) {
            productEventProducer.publishProductImagesDetached(id, removedMediaIds);
        }

        return ProductResponse.fromEntity(saved);
    }

    public void deleteProduct(String id, String sellerId) {
        Product existingProduct = findByIdOrThrow(id);
        checkOwnership(existingProduct, sellerId);

        Query query = Query.query(Criteria.where("id").is(id));

        Product deleted = mongoTemplate.findAndRemove(query, Product.class);

        if (deleted == null) {
            throw new ProductNotFoundException(id);
        }

        productEventProducer.publishProductDeleted(deleted.getId());
    }

    public void verifyOwnership(String id, String sellerId) {
        if (sellerId == null || sellerId.isBlank()) {
            throw new ResponseStatusException(HttpStatus.BAD_REQUEST, "X-User-Id must not be blank");
        }
        checkOwnership(findByIdOrThrow(id), sellerId);
    }

    private Product findByIdOrThrow(String id) {
        return productRepository.findById(id)
                .orElseThrow(() -> new ProductNotFoundException(id));
    }

    private void checkOwnership(Product product, String sellerId) {
        if (!product.getSellerId().equals(sellerId)) {
            throw new ProductOwnershipException();
        }
    }
}
