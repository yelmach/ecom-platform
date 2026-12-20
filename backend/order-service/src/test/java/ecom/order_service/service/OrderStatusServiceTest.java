package ecom.order_service.service;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.Optional;

import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.web.client.RestClientException;
import org.springframework.web.server.ResponseStatusException;

import ecom.order_service.dto.request.UpdateStatusRequest;
import ecom.order_service.model.Order;
import ecom.order_service.model.OrderItem;
import ecom.order_service.model.OrderStatus;
import ecom.order_service.repository.OrderRepository;
import ecom.order_service.repository.OrderStatusRepository;

class OrderStatusServiceTest {
    private final OrderRepository orders = mock(OrderRepository.class);
    private final OrderStatusRepository statuses = mock(OrderStatusRepository.class);
    private final CartProductClient products = mock(CartProductClient.class);
    private final OrderStatusService service = new OrderStatusService(orders, statuses, products);
    private final Order order = new Order("buyer", "checkout", List.of(
            new OrderItem("product", "seller", "Mouse", null, 2, BigDecimal.TEN)), "12 Example Street",
            Instant.EPOCH);

    @Test
    void reservesCancellationAndLetsEitherOwnerResumeWithoutChangingTheActor() {
        when(orders.findById(order.getId())).thenReturn(Optional.of(order));
        when(statuses.startCancellation(order.getId(), "buyer")).thenAnswer(invocation -> {
            ReflectionTestUtils.setField(order, "cancellationRequestedBy", "buyer");
            return Optional.of(order);
        });
        doThrow(new RestClientException("Timeout")).doNothing().when(products)
                .restoreCancelledOrderStock(order.getId().toHexString(), order.getItems());
        when(statuses.changeStatus(order.getId(), OrderStatus.IN_PROCESS, OrderStatus.CANCELLED, "buyer", "buyer"))
                .thenAnswer(invocation -> {
                    ReflectionTestUtils.setField(order, "status", OrderStatus.CANCELLED);
                    ReflectionTestUtils.setField(order, "cancellationRequestedBy", null);
                    return Optional.of(order);
                });

        assertThatThrownBy(() -> service.changeStatus("buyer", "CLIENT",
                new UpdateStatusRequest(order.getId().toHexString(), OrderStatus.CANCELLED))).isInstanceOfSatisfying(ResponseStatusException.class,
                        ex -> assertThat(ex.getStatusCode().value()).isEqualTo(503));

        var result = service.changeStatus("seller", "SELLER",
                new UpdateStatusRequest(order.getId().toHexString(), OrderStatus.CANCELLED));
        assertThat(result.status()).isEqualTo(OrderStatus.CANCELLED);
        verify(statuses).startCancellation(order.getId(), "buyer");
        verify(statuses, never()).startCancellation(order.getId(), "seller");
        verify(statuses).changeStatus(order.getId(), OrderStatus.IN_PROCESS, OrderStatus.CANCELLED, "buyer", "buyer");
    }

    @Test
    void reportsAnAlreadyCancelledOrderToBothOwnersWithoutRestoringStockAgain() {
        ReflectionTestUtils.setField(order, "status", OrderStatus.CANCELLED);
        when(orders.findById(order.getId())).thenReturn(Optional.of(order));
        var request = new UpdateStatusRequest(order.getId().toHexString(), OrderStatus.CANCELLED);

        assertAlreadyCancelled("buyer", "CLIENT", request);
        assertAlreadyCancelled("seller", "SELLER", request);
        verifyNoInteractions(products, statuses);
    }

    private void assertAlreadyCancelled(String userId, String role, UpdateStatusRequest request) {
        assertThatThrownBy(() -> service.changeStatus(userId, role, request))
                .isInstanceOfSatisfying(ResponseStatusException.class, ex -> {
                    assertThat(ex.getStatusCode()).isEqualTo(HttpStatus.CONFLICT);
                    assertThat(ex.getReason()).isEqualTo("This order has already been cancelled.");
                    assertThat(ex.getBody().getProperties()).containsEntry("orderStatus", "CANCELLED");
                });
    }

    @Test
    void rejectsBuyersWhoTryToShipAndSellersWhoDoNotOwnTheOrder() {
        when(orders.findById(order.getId())).thenReturn(Optional.of(order));

        assertThatThrownBy(() -> service.changeStatus("buyer", "CLIENT",
                new UpdateStatusRequest(order.getId().toHexString(), OrderStatus.SHIPPED))).isInstanceOfSatisfying(ResponseStatusException.class,
                        ex -> assertThat(ex.getStatusCode().value()).isEqualTo(403));
        assertThatThrownBy(() -> service.changeStatus("another-seller", "SELLER",
                new UpdateStatusRequest(order.getId().toHexString(), OrderStatus.CANCELLED))).isInstanceOfSatisfying(ResponseStatusException.class,
                        ex -> assertThat(ex.getStatusCode().value()).isEqualTo(404));
        verifyNoInteractions(products, statuses);
    }
}
