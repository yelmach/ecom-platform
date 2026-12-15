package ecom.order_service.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatExceptionOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.verifyNoMoreInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

import org.bson.types.ObjectId;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import ecom.order_service.dto.request.AddCartItemRequest;
import ecom.order_service.exception.CartException;
import ecom.order_service.helpers.CartHelper;
import ecom.order_service.model.Cart;
import ecom.order_service.model.CartItem;
import ecom.order_service.dto.response.CartResponse;
import ecom.order_service.dto.response.ProductDetails;
import ecom.order_service.dto.response.CartResponse.Availability;
import ecom.order_service.repository.CartRepository;

class CartServiceTest {

    private static final String BUYER = "buyer-1";
    private final CartRepository store = mock(CartRepository.class);
    private final CartProductClient products = mock(CartProductClient.class);
    private final CartService service = new CartService(store, new CartHelper(store, products));

    @Test
    void emptyCartDoesNotFetchProductsAndClearIsScopedToBuyer() {
        assertThat(service.getCart(BUYER).items()).isEmpty();
        assertThat(service.getCart("buyer-2").total()).isEqualByComparingTo("0.00");
        service.clearCart(BUYER);
        verify(store).clearCart(eq(BUYER), any(Instant.class));
        verifyNoInteractions(products);
    }

    @Test
    void readsLivePricesAndExcludesUnavailableItemsFromTheTotal() {
        when(store.find(BUYER)).thenReturn(cart(new CartItem("keyboard", 2), new CartItem("mouse", 2),
                new CartItem("headset", 1), new CartItem("monitor", 1), new CartItem("cable", 3)));
        var productIds = List.of("keyboard", "mouse", "headset", "monitor", "cable");
        when(products.findAll(productIds)).thenReturn(Map.of(
                "cable", new ProductDetails("cable", "Cable", new BigDecimal("0.10"), 9, List.of()),
                "mouse", new ProductDetails("mouse", "Mouse", new BigDecimal("30"), 1, List.of()),
                "keyboard", new ProductDetails("keyboard", "Keyboard", new BigDecimal("10.01"), 10,
                        List.of("front", "back")),
                "headset", new ProductDetails("headset", "Headset", new BigDecimal("30"), 0, List.of())));

        var response = service.getCart(BUYER);

        assertThat(response.items()).extracting(CartResponse.Item::productId).containsExactlyElementsOf(productIds);
        assertThat(response.items()).extracting(CartResponse.Item::availability).containsExactly(
                Availability.AVAILABLE, Availability.INSUFFICIENT_STOCK,
                Availability.OUT_OF_STOCK, Availability.DELETED, Availability.AVAILABLE);
        assertThat(response.items().getFirst().quantityTotalPrice()).isEqualByComparingTo("20.02");
        assertThat(response.items().getFirst().mediaIds()).containsExactly("front", "back");
        assertThat(response.total()).isEqualByComparingTo("20.32");
        assertThat(service.getCart("another-buyer").items()).isEmpty();
        verify(products).findAll(productIds);
        verifyNoMoreInteractions(products);
    }

    @Test
    void repeatedAddIncreasesQuantityAndRetriesAfterConcurrentChange() {
        Cart original = cart(new CartItem("keyboard", 1));
        Cart concurrent = cart(new CartItem("keyboard", 2));
        when(store.find(BUYER)).thenReturn(original, concurrent);
        when(products.find("keyboard")).thenReturn(product("keyboard", "Keyboard", "10", 5));
        when(store.replaceItems(eq(concurrent), eq(List.of(new CartItem("keyboard", 3))), any(Instant.class)))
                .thenReturn(true);

        service.addToCart(BUYER, new AddCartItemRequest("keyboard", BigDecimal.ONE));

        verify(store).replaceItems(eq(original), eq(List.of(new CartItem("keyboard", 2))), any(Instant.class));
        verify(store).replaceItems(eq(concurrent), eq(List.of(new CartItem("keyboard", 3))), any(Instant.class));
    }

    @Test
    void stockConflictReportsAvailableQuantityAndLowerQuantityCanBeSaved() {
        Cart cart = cart(new CartItem("keyboard", 4));
        when(store.find(BUYER)).thenReturn(cart);
        when(products.find("keyboard")).thenReturn(product("keyboard", "Keyboard", "10", 2));
        when(store.replaceItems(eq(cart), eq(List.of(new CartItem("keyboard", 2))), any(Instant.class)))
                .thenReturn(true);

        var request = new AddCartItemRequest("keyboard", BigDecimal.ONE);

        assertThatExceptionOfType(CartException.class)
                .isThrownBy(() -> service.addToCart(BUYER, request))
                .satisfies(error -> {
                    assertThat(error.status()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(error.details()).containsEntry("availableQuantity", 2);
                });
        assertThatExceptionOfType(CartException.class)
                .isThrownBy(() -> service.updateItemQuantity(BUYER, "keyboard", 3));
        service.updateItemQuantity(BUYER, "keyboard", 2);

        verify(store).replaceItems(eq(cart), eq(List.of(new CartItem("keyboard", 2))), any(Instant.class));
    }

    @Test
    void removingDeletedProductDoesNotRequireCatalogAvailability() {
        Cart cart = cart(new CartItem("deleted", 1));
        when(store.find(BUYER)).thenReturn(cart);
        when(store.replaceItems(eq(cart), eq(List.of()), any(Instant.class))).thenReturn(true);

        service.remove(BUYER, "deleted");

        verify(store).replaceItems(eq(cart), eq(List.of()), any(Instant.class));
        verifyNoInteractions(products);
    }

    @Test
    void readsOnlyRemainingItemsAfterRemoval() {
        var keyboard = new CartItem("keyboard", 1);
        var original = cart(new CartItem("mouse", 1), keyboard);
        var remaining = List.of(keyboard);
        when(store.find(BUYER)).thenReturn(original, cart(keyboard));
        when(store.replaceItems(eq(original), eq(remaining), any(Instant.class))).thenReturn(true);
        when(products.findAll(List.of("keyboard"))).thenReturn(Map.of(
                "keyboard", new ProductDetails("keyboard", "Keyboard", BigDecimal.TEN, 5, List.of())));

        service.remove(BUYER, "mouse");

        assertThat(service.getCart(BUYER).items()).extracting(CartResponse.Item::productId)
                .containsExactly("keyboard");
        verify(products).findAll(List.of("keyboard"));
        verifyNoMoreInteractions(products);
    }

    private Cart cart(CartItem... items) {
        return new Cart(new ObjectId(), BUYER, List.of(items), Instant.EPOCH, Instant.EPOCH);
    }

    private Optional<ProductDetails> product(String id, String name, String price, int stock) {
        return Optional.of(new ProductDetails(id, name, new BigDecimal(price), stock, List.of()));
    }
}
