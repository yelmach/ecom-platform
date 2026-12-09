package ecom.product_service.controller;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;

import com.fasterxml.jackson.databind.ObjectMapper;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import ecom.product_service.dto.request.ProductRequest;
import ecom.product_service.dto.request.ProductUpdateRequest;
import ecom.product_service.dto.response.ProductResponse;
import ecom.product_service.model.ProductCategory;
import ecom.product_service.service.ProductService;

@WebMvcTest(controllers = ProductController.class)
@ContextConfiguration(classes = ProductController.class)
class ProductControllerTest {

        @Autowired
        private MockMvc mockMvc;

        @Autowired
        private ObjectMapper objectMapper;

        @MockitoBean
        private ProductService productService;

        @Test
        void unsupportedContentTypeReturns415() throws Exception {
                var mvc = org.springframework.test.web.servlet.setup.MockMvcBuilders
                        .standaloneSetup(new ProductController(productService))
                        .setControllerAdvice(new ecom.product_service.exception.GlobalExceptionHandler()).build();
                mvc.perform(post("/products").header("X-User-Id", "seller-1")
                        .contentType(MediaType.TEXT_PLAIN).content("invalid"))
                        .andExpect(status().isUnsupportedMediaType());
        }

        @Test
        void getProductById_ShouldReturn200() throws Exception {
                ProductResponse response = ProductResponse.builder()
                                .id("prod-1")
                                .name("Keyboard")
                                .price(89.99)
                                .quantity(3)
                                .mediaIds(List.of())
                                .sellerId("seller-1")
                                .build();

                when(productService.getProductById("prod-1")).thenReturn(response);

                mockMvc.perform(get("/products/prod-1"))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.id").value("prod-1"))
                                .andExpect(jsonPath("$.name").value("Keyboard"));
        }

        @Test
        void createProduct_ShouldReturn201() throws Exception {
                ProductRequest request = new ProductRequest();
                request.setName("Mouse");
                request.setCategory(ProductCategory.MOUSE);
                request.setDescription("Gaming");
                request.setPrice(49.99);
                request.setQuantity(5);

                ProductResponse response = ProductResponse.builder()
                                .id("prod-2")
                                .name("Mouse")
                                .category("mouse")
                                .description("Gaming")
                                .price(49.99)
                                .quantity(5)
                                .mediaIds(List.of())
                                .sellerId("seller-1")
                                .build();

                when(productService.createProduct(any(ProductRequest.class), eq("seller-1"))).thenReturn(response);

                mockMvc.perform(post("/products")
                                .header("X-User-Id", "seller-1")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content(objectMapper.writeValueAsString(request)))
                                .andExpect(status().isCreated())
                                .andExpect(jsonPath("$.id").value("prod-2"))
                                .andExpect(jsonPath("$.category").value("mouse"))
                                .andExpect(jsonPath("$.name").value("Mouse"));
        }

        @Test
        void publishesTheFixedCategoryOptions() throws Exception {
                mockMvc.perform(get("/products/categories"))
                        .andExpect(status().isOk())
                        .andExpect(jsonPath("$.length()").value(11))
                        .andExpect(jsonPath("$[3].id").value("desktop-pcs"))
                        .andExpect(jsonPath("$[3].label").value("Desktop PCs"))
                        .andExpect(jsonPath("$[6].id").value("mouse"));
        }

        @ParameterizedTest
        @ValueSource(strings = {"{}", "{\"category\":null}", "{\"category\":\"unknown\"}",
                "{\"category\":\"MOUSE\"}", "{\"category\":0}"})
        void createRequiresAnExactCategoryId(String body) throws Exception {
                var request = (com.fasterxml.jackson.databind.node.ObjectNode) objectMapper.readTree(body);
                request.put("name", "Mouse").put("price", 10).put("quantity", 1);
                mockMvc.perform(post("/products").header("X-User-Id", "seller-1")
                        .contentType(MediaType.APPLICATION_JSON).content(request.toString()))
                        .andExpect(status().isBadRequest());
        }

        @ParameterizedTest
        @ValueSource(strings = {"null", "\"\"", "\"unknown\"", "\"MOUSE\""})
        void rejectsAnInvalidCategoryWhenExplicitlyUpdated(String category) throws Exception {
                mockMvc.perform(put("/products/prod-1").header("X-User-Id", "seller-1")
                        .contentType(MediaType.APPLICATION_JSON).content("{\"category\":" + category + "}"))
                        .andExpect(status().isBadRequest());
        }

        @Test
        void updateProduct_ShouldReturn200() throws Exception {
                ProductResponse response = ProductResponse.builder()
                                .id("prod-1")
                                .name("Keyboard Pro")
                                .price(99.99)
                                .quantity(3)
                                .mediaIds(List.of())
                                .sellerId("seller-1")
                                .build();

                when(productService.updateProduct(eq("prod-1"), any(ProductUpdateRequest.class), eq("seller-1")))
                                .thenReturn(response);

                mockMvc.perform(put("/products/prod-1")
                                .header("X-User-Id", "seller-1")
                                .contentType(MediaType.APPLICATION_JSON)
                                .content("{\"name\":\"Keyboard Pro\",\"price\":99.99}"))
                                .andExpect(status().isOk())
                                .andExpect(jsonPath("$.name").value("Keyboard Pro"));
        }

        @Test
        void deleteProduct_ShouldReturn204() throws Exception {
                mockMvc.perform(delete("/products/prod-1")
                                .header("X-User-Id", "seller-1"))
                                .andExpect(status().isNoContent());
        }
}
