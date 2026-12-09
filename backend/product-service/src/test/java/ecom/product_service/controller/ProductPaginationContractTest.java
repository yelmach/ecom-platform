package ecom.product_service.controller;

import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import java.util.List;
import java.util.stream.IntStream;

import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.data.domain.PageImpl;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.mongodb.core.mapping.MongoMappingContext;
import org.springframework.test.context.ContextConfiguration;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import ecom.product_service.ProductServiceApplication;
import ecom.product_service.dto.request.ProductSearch;
import ecom.product_service.dto.response.ProductResponse;
import ecom.product_service.service.ProductService;

@WebMvcTest(controllers = ProductController.class, properties = "server.port=0")
@ContextConfiguration(classes = ProductServiceApplication.class)
class ProductPaginationContractTest {

	@Autowired
	private MockMvc mockMvc;

	@MockitoBean
	private ProductService productService;

	// The application enables Mongo auditing; pagination needs no database.
	@MockitoBean(name = "mongoMappingContext")
	private MongoMappingContext mongoMappingContext;

	@ParameterizedTest
	@CsvSource({
			"/products, 0, 25, 3",
			"/products, 2, 25, 3",
			"/products, 0, 0, 0",
			"/products/me, 0, 25, 3",
			"/products/me, 2, 25, 3",
			"/products/me, 0, 0, 0"
	})
	void listsUseNestedPageMetadata(String endpoint, int number, long total, int totalPages) throws Exception {
		int count = (int) Math.min(10, Math.max(0, total - number * 10L));
		List<ProductResponse> content = IntStream.range(0, count)
				.mapToObj(index -> ProductResponse.builder().id("product-" + index).name("Keyboard").build())
				.toList();
		var page = new PageImpl<>(content, PageRequest.of(number, 10), total);
		when(productService.getProducts(ProductSearch.fromParameters(String.valueOf(number), "10", null, null,
				null, null, null))).thenReturn(page);
		when(productService.getProductsBySeller("seller-1", number, 10)).thenReturn(page);

		var result = mockMvc.perform(get(endpoint)
				.header("X-User-Id", "seller-1")
				.param("page", String.valueOf(number)).param("size", "10"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content").isArray())
				.andExpect(jsonPath("$.page.number").value(number))
				.andExpect(jsonPath("$.page.size").value(10))
				.andExpect(jsonPath("$.page.totalElements").value(total))
				.andExpect(jsonPath("$.page.totalPages").value(totalPages))
				.andExpect(jsonPath("$.totalElements").doesNotExist())
				.andExpect(jsonPath("$.last").doesNotExist())
				.andReturn();
		System.out.println(endpoint + " page " + number + ": " + result.getResponse().getContentAsString());
	}

	@Test
	void publicDefaultsToTwentyWhileSellerListStillDefaultsToTen() throws Exception {
		var publicSearch = ProductSearch.fromParameters(null, null, null, null, null, null, null);
		when(productService.getProducts(publicSearch)).thenReturn(Page.empty(publicSearch.pageable()));
		when(productService.getProductsBySeller("seller-1", 0, 10))
				.thenReturn(Page.empty(PageRequest.of(0, 10)));

		mockMvc.perform(get("/products"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.content").isEmpty())
				.andExpect(jsonPath("$.page.number").value(0))
				.andExpect(jsonPath("$.page.totalElements").value(0))
				.andExpect(jsonPath("$.page.size").value(20));
		mockMvc.perform(get("/products/me").header("X-User-Id", "seller-1"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.page.size").value(10));
	}

	@Test
	void forwardsCombinedFiltersAndExplicitMaximumPageSize() throws Exception {
		var search = ProductSearch.fromParameters("1", "100", "mechanical key", "keyboards", "10", "90", "priceDesc");
		when(productService.getProducts(search)).thenReturn(Page.empty(search.pageable()));

		mockMvc.perform(get("/products").param("page", "1").param("size", "100")
				.param("q", "mechanical key").param("category", "keyboards")
				.param("minPrice", "10").param("maxPrice", "90").param("sort", "priceDesc"))
				.andExpect(status().isOk())
				.andExpect(jsonPath("$.page.number").value(1))
				.andExpect(jsonPath("$.page.size").value(100));
	}

	@ParameterizedTest
	@CsvSource({"page,-1", "page,2147483648", "size,0", "size,101", "size,''", "size,1.5",
			"category,unknown", "category,''", "category,'mouse,keyboards'", "sort,oldest", "sort,''",
			"minPrice,NaN", "minPrice,-1", "maxPrice,Infinity", "maxPrice,''", "maxPrice,1e309"})
	void invalidFiltersAndPaginationReturn400(String parameter, String value) throws Exception {
		mockMvc.perform(get("/products").param(parameter, value)).andExpect(status().isBadRequest());
	}

	@Test
	void reversedPriceBoundsReturn400() throws Exception {
		mockMvc.perform(get("/products").param("minPrice", "50").param("maxPrice", "10"))
				.andExpect(status().isBadRequest());
	}
}
