package ecom.order_service.cart;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.anyList;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import ecom.order_service.cart.client.CartProductClient;
import ecom.order_service.cart.client.CartProductClient.Product;
import ecom.order_service.cart.dto.response.CartResponse;
import ecom.order_service.cart.dto.response.CartResponse.Availability;
import ecom.order_service.cart.exceptions.CartException;
import ecom.order_service.cart.models.Cart;
import ecom.order_service.cart.models.CartItem;
import ecom.order_service.cart.repository.CartRepository;
import ecom.order_service.cart.services.CartService;

class CartServiceTest {
    private final CartRepository store = mock(CartRepository.class);
    private final CartProductClient products = mock(CartProductClient.class);
    private final CartService service = new CartService(store, products);

    @Test
    void repeatedAddUsesTheLatestQuantityAfterAConcurrentWrite() {
        Cart first = cart(new CartItem("keyboard", 1));
        Cart latest = cart(new CartItem("keyboard", 3));
        when(store.find("buyer")).thenReturn(first, latest);
        when(products.find(List.of("keyboard"))).thenReturn(Map.of("keyboard", product("keyboard", 5)));
        when(store.write(eq("buyer"), eq(latest), anyList())).thenReturn(true);

        CartResponse result = service.changeQuantity("buyer", "keyboard", 1, true);

        verify(store).write("buyer", first, List.of(new CartItem("keyboard", 2)));
        verify(store).write("buyer", latest, List.of(new CartItem("keyboard", 4)));
        assertThat(result.totalAmount()).isEqualByComparingTo("79.96");
    }

    @Test
    void readKeepsUnavailableItemsAndPricesOnlyAvailableLinesInTheTotal() {
        when(store.find("buyer")).thenReturn(cart(new CartItem("keyboard", 2), new CartItem("mouse", 8),
                new CartItem("monitor", 1), new CartItem("deleted", 1)));
        when(products.find(anyList())).thenReturn(Map.of("keyboard", product("keyboard", 5),
                "mouse", product("mouse", 3), "monitor", product("monitor", 0)));

        CartResponse result = service.read("buyer");

        assertThat(result.items()).extracting(CartResponse.CartItemResponse::availability).containsExactly(Availability.AVAILABLE,
                Availability.INSUFFICIENT_STOCK, Availability.OUT_OF_STOCK, Availability.DELETED);
        assertThat(result.totalAmount()).isEqualByComparingTo("39.98");
        assertThat(result.items().getFirst().mediaIds()).containsExactly("image-1");
        assertThat(result.items().getLast().mediaIds()).isEmpty();
    }

    @Test
    void aboveStockReturnsTheAvailableQuantityAndLoweringTheQuantityRepairsTheLine() {
        Cart previous = cart(new CartItem("keyboard", 4));
        when(store.find("buyer")).thenReturn(previous);
        when(products.find(anyList())).thenReturn(Map.of("keyboard", product("keyboard", 3)));
        when(store.write("buyer", previous, List.of(new CartItem("keyboard", 3)))).thenReturn(true);

        assertThatThrownBy(() -> service.changeQuantity("buyer", "keyboard", 4, false))
                .isInstanceOfSatisfying(CartException.class, error -> {
                    assertThat(error.status()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(error.details()).containsEntry("availableQuantity", 3);
                });

        CartResponse repaired = service.changeQuantity("buyer", "keyboard", 3, false);
        assertThat(repaired.totalAmount()).isEqualByComparingTo("59.97");
    }

    @Test
    void removeAndClearDoNotNeedProductService() {
        service.remove("buyer", "deleted");
        service.clear("buyer");
        service.clear("other-buyer");

        verify(store).remove("buyer", "deleted");
        verify(store).clear("buyer");
        verify(store).clear("other-buyer");
        verifyNoInteractions(products);
    }

    private Cart cart(CartItem... items) {
        return new Cart("cart-id", "buyer", List.of(items), Instant.EPOCH, Instant.EPOCH);
    }

    private Product product(String id, int stock) {
        return new Product(id, id, new BigDecimal("19.99"), stock, List.of("image-1"));
    }
}
