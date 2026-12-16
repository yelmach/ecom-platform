package ecom.product_service.controller;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import ecom.product_service.exception.GlobalExceptionHandler;
import ecom.product_service.model.Product;
import ecom.product_service.repository.ProductRepository;
import ecom.product_service.service.CheckoutStockService;
import ecom.product_service.service.MediaValidationService;
import ecom.product_service.service.ProductService;

class InternalProductControllerTest {
    private ProductRepository repository;
    private MockMvc mvc;
    private CheckoutStockService checkoutStock;

    @BeforeEach
    void setUp() {
        repository = mock(ProductRepository.class);
        checkoutStock = mock(CheckoutStockService.class);
        ProductService service = new ProductService(repository, mock(MediaValidationService.class),
                mock(org.springframework.data.mongodb.core.MongoTemplate.class),
                mock(ecom.product_service.event.ProductEventProducer.class));
        mvc = MockMvcBuilders.standaloneSetup(new InternalProductController(service, checkoutStock))
                .setControllerAdvice(new GlobalExceptionHandler()).build();
    }

    @Test
    void ownerReceives204AndOtherSellerReceives403() throws Exception {
        when(repository.findById("prod-1")).thenReturn(Optional.of(
                Product.builder().id("prod-1").sellerId("seller-1").build()));
        mvc.perform(get("/internal/products/prod-1/ownership").header("X-User-Id", "seller-1"))
                .andExpect(status().isNoContent());
        mvc.perform(get("/internal/products/prod-1/ownership").header("X-User-Id", "seller-2"))
                .andExpect(status().isForbidden());
    }

    @Test
    void missingProductReceives404() throws Exception {
        when(repository.findById("missing")).thenReturn(Optional.empty());
        mvc.perform(get("/internal/products/missing/ownership").header("X-User-Id", "seller-1"))
                .andExpect(status().isNotFound());
    }

    @Test
    void missingOrBlankIdentityReceives400() throws Exception {
        mvc.perform(get("/internal/products/prod-1/ownership")).andExpect(status().isBadRequest());
        mvc.perform(get("/internal/products/prod-1/ownership").header("X-User-Id", " "))
                .andExpect(status().isBadRequest());
    }

    @Test
    void looksUpAllRequestedIdsWithOneRepositoryCallAndOmitsMissingProducts() throws Exception {
        var productIds = List.of("507F1F77BCF86CD799439011", "missing", "prod-2");
        when(repository.findAllById(productIds)).thenReturn(List.of(
                Product.builder().id("prod-2").name("Mouse").price(10.25).quantity(3).build(),
                Product.builder().id("507f1f77bcf86cd799439011").name("Keyboard").price(125.50)
                        .quantity(4).build()));

        mvc.perform(post("/internal/products/lookup").contentType(MediaType.APPLICATION_JSON)
                .content("""
                        {"productIds":["507F1F77BCF86CD799439011","missing","prod-2"]}
                        """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(2))
                .andExpect(jsonPath("$[0].id").value("prod-2"))
                .andExpect(jsonPath("$[0].quantity").value(3))
                .andExpect(jsonPath("$[1].id").value("507f1f77bcf86cd799439011"))
                .andExpect(jsonPath("$[1].name").value("Keyboard"));
        verify(repository).findAllById(productIds);
        verifyNoMoreInteractions(repository);
    }
    @Test
    void deductsAndRestoresStockThroughTheInternalEndpoint() throws Exception {
        UUID operation = UUID.randomUUID();
        String uri = "/internal/products/prod-1/checkout-stock/" + operation;
        when(checkoutStock.deduct("prod-1", operation, 2)).thenReturn(true);

        mvc.perform(put(uri).param("quantity", "2")).andExpect(status().isNoContent());
        mvc.perform(put(uri).param("quantity", "3")).andExpect(status().isConflict());
        mvc.perform(put(uri).param("quantity", "0")).andExpect(status().isBadRequest());
        mvc.perform(delete(uri).param("quantity", "2")).andExpect(status().isNoContent());

        verify(checkoutStock).restore("prod-1", operation, 2);
    }

}
