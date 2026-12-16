package ecom.order_service.service;

import java.util.List;

import org.springframework.stereotype.Service;

import ecom.order_service.dto.checkout.Review;
import ecom.order_service.dto.request.CreateOrderRequest;
import ecom.order_service.dto.response.CreateOrderResponse;
import ecom.order_service.dto.response.CreateOrderResponse.Status;
import ecom.order_service.helpers.CheckoutReviewUtil;
import ecom.order_service.model.Cart;
import ecom.order_service.repository.CartRepository;
import lombok.RequiredArgsConstructor;

@Service
@RequiredArgsConstructor
public class CheckoutService {

    private final CartRepository carts;
    private final CheckoutReviewUtil checkoutReview;
    private final CheckoutOrders checkoutOrders;

    public CreateOrderResponse createOrder(String buyerId, CreateOrderRequest request) {
        var saved = checkoutOrders.findSavedCheckout(buyerId, request.checkoutId());
        if (saved != null) {
            return saved;
        }

        Cart cart = carts.find(buyerId);
        Review review = checkoutReview.review(cart == null ? List.of() : cart.getItems(), request);
        if (!review.hasChanges()) {
            return checkoutOrders.place(cart, request, review.lines());
        }
        if (!review.issues().isEmpty()) {
            // A duplicate can reach this branch after the first request removes the purchased lines.
            saved = checkoutOrders.findSavedCheckout(buyerId, request.checkoutId());
            if (saved != null) {
                return saved;
            }
            return new CreateOrderResponse(request.checkoutId(), Status.CART_CHANGED,
                    "Some selected items changed. Review your cart to continue.", List.of(), null, List.of(), review.issues());
        }
        return new CreateOrderResponse(request.checkoutId(), Status.PRICE_CHANGED,
                "Review the updated prices and total, then confirm again.", review.quote(), review.total(), List.of(), List.of());
    }
}
