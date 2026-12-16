import { CurrencyPipe, Location } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { MatButton } from '@angular/material/button';
import { MatIcon } from '@angular/material/icon';
import { RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { CartService, cartErrorMessage, selectedTotal } from '../../../core/services/cart.service';
import { CartResponse } from '../../../core/models/cart';
import { CheckoutLineIssue, CheckoutRequest, CheckoutReviewResponse } from '../../../core/models/checkout';
import { CheckoutService } from '../../../core/services/checkout.service';
import { readCheckoutSelection } from './checkout-selection';

type CheckoutAttempt = Pick<CheckoutRequest, 'checkoutId' | 'items' | 'totalAmount'>;
type CheckoutHistory = { checkoutAttempt?: CheckoutAttempt };

@Component({
  selector: 'app-checkout-review',
  imports: [CurrencyPipe, MatButton, MatIcon, RouterLink],
  templateUrl: './checkout-review.html',
  styleUrls: ['../cart/cart-page.scss', './checkout-review.scss'],
})
export class CheckoutReview implements OnInit {
  private readonly cartService = inject(CartService);
  private readonly checkoutService = inject(CheckoutService);
  private readonly location = inject(Location);
  private readonly history = this.location.getState() as CheckoutHistory;
  readonly selectedProductIds = readCheckoutSelection(this.history) ?? [];
  private readonly requested = new Set(this.selectedProductIds);

  private checkoutId = this.history?.checkoutAttempt?.checkoutId;
  private readonly attempt = signal<CheckoutAttempt | undefined>(this.history?.checkoutAttempt);
  readonly recovering = computed(() => this.attempt() !== undefined && this.hasUnavailableSelection());

  readonly cart = signal<CartResponse | null>(null);
  readonly loading = signal(true);
  readonly error = signal('');
  readonly address = signal('');
  readonly payOnDelivery = signal(false);
  readonly submitting = signal(false);
  readonly created = signal<CheckoutReviewResponse | null>(null);
  readonly submitError = signal('');
  readonly message = signal('');
  readonly issues = signal<CheckoutLineIssue[]>([]);
  readonly items = computed(() => (this.cart()?.items ?? []).filter(
    (item) => item.availability === 'AVAILABLE' && this.requested.has(item.productId),
  ));
  readonly total = computed(() => selectedTotal(this.items()));
  readonly amountToPay = computed(() => this.created()?.total ?? this.attempt()?.totalAmount ?? this.total());
  readonly selectionIssues = computed<CheckoutLineIssue[]>(() => {
    const cart = this.cart();
    if (!cart) return [];
    const byId = new Map(cart.items.map((item) => [item.productId, item]));
    return [...this.requested].flatMap((productId) => {
      const item = byId.get(productId);
      const productName = item?.productName ?? null;
      switch (item?.availability) {
        case 'AVAILABLE': return [];
        case 'DELETED': return [{ productId, productName, message: 'This product was removed from the catalog.' }];
        case 'OUT_OF_STOCK': return [{ productId, productName, message: 'This product is out of stock.' }];
        case 'INSUFFICIENT_STOCK':
          return [{ productId, productName, message: `Only ${item.availableQuantity} in stock.` }];
        default: return [{ productId, productName, message: 'A selected item is no longer in your cart.' }];
      }
    });
  });
  readonly hasUnavailableSelection = computed(() => this.selectionIssues().length > 0);
  readonly canConfirm = computed(() => this.address().trim().length > 0 && this.payOnDelivery() && !this.loading() &&
    !this.created() && !this.submitting() && this.issues().length === 0 &&
    (this.attempt() !== undefined || (this.items().length > 0 && !this.hasUnavailableSelection())));

  ngOnInit(): void {
    this.load();
  }

  load(): void {
    this.loading.set(true);
    this.error.set('');
    this.cartService.getCart().pipe(
      finalize(() => this.loading.set(false)),
    ).subscribe({
      next: (cart) => this.cart.set(cart),
      error: (error: unknown) => this.error.set(cartErrorMessage(error, 'We could not load your checkout review.')),
    });
  }

  updateAddress(address: string): void {
    this.address.set(address);
    this.message.set('');
  }

  confirm(event: Event): void {
    event.preventDefault();
    if (!this.canConfirm()) return;

    const items = this.attempt()?.items ?? this.items().flatMap(({ productId, quantity, unitPrice }) =>
      unitPrice === null ? [] : [{ productId, quantity, unitPrice }],
    );
    if (!this.attempt() && items.length !== this.items().length) {
      this.submitError.set('Some selected items have no price. Review your cart to continue.');
      return;
    }

    const deliveryAddress = this.address().trim();
    this.submitting.set(true);
    this.submitError.set('');
    this.message.set('');
    this.checkoutId ??= crypto.randomUUID();
    const attempt = { checkoutId: this.checkoutId, items, totalAmount: this.amountToPay() };
    this.saveAttempt(attempt);
    this.checkoutService.review({ ...attempt, deliveryAddress, paymentMethod: 'PAY_ON_DELIVERY' }).pipe(
      finalize(() => this.submitting.set(false)),
    ).subscribe({
      next: (response) => {
        this.created.set(response);
        this.saveAttempt(undefined);
      },
      error: (error: unknown) => this.handleReviewError(error),
    });
  }

  private saveAttempt(checkoutAttempt: CheckoutAttempt | undefined): void {
    this.attempt.set(checkoutAttempt);
    this.location.replaceState(this.location.path(), '', {
      ...this.location.getState() as CheckoutHistory,
      checkoutAttempt,
    });
  }

  private handleReviewError(error: unknown): void {
    if (error instanceof HttpErrorResponse && error.status === 409) {
      const response = error.error as CheckoutReviewResponse | null;
      if (response?.status === 'PRICE_CHANGED') {
        this.saveAttempt(undefined);
        const updatedItems = new Map(response.items.map((item) => [item.productId, item]));
        this.cart.update((cart) => cart && {
          ...cart,
          items: cart.items.map((item) => updatedItems.get(item.productId) ?? item),
        });
        this.message.set(response.message);
        return;
      }
      if (response?.status === 'CART_CHANGED') {
        this.saveAttempt(undefined);
        const names = new Map(this.items().map((item) => [item.productId, item.productName]));
        this.issues.set(response.issues.map((issue) => ({
          ...issue,
          productName: issue.productName ?? names.get(issue.productId) ?? null,
        })));
        this.submitError.set(response.message);
        return;
      }
    }
    this.submitError.set(cartErrorMessage(error, 'We could not complete your checkout. Try again.'));
  }
}
