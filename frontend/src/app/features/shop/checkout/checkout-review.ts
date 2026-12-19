import { CurrencyPipe, Location } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButton } from '@angular/material/button';
import { MatCheckbox } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIcon } from '@angular/material/icon';
import { MatInput } from '@angular/material/input';
import { Router, RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { CartService, cartErrorMessage, selectedTotal } from '../../../core/services/cart.service';
import { CartItem, CartResponse, readSelectedProductIds } from '../../../core/models/cart';
import { CheckoutConflictDetails } from '../../../core/models/order';
import { OrderService } from '../../../core/services/order.service';

@Component({
  selector: 'app-checkout-review',
  imports: [CurrencyPipe, MatButton, MatCheckbox, MatFormFieldModule, MatIcon, MatInput,
    ReactiveFormsModule, RouterLink],
  templateUrl: './checkout-review.html',
  styleUrl: '../cart/cart-page.scss',
})
export class CheckoutReview implements OnInit {
  private readonly cartService = inject(CartService);
  private readonly orderService = inject(OrderService);
  private readonly location = inject(Location);
  private readonly router = inject(Router);
  private readonly selectedIds = readSelectedProductIds(this.location.getState());
  private readonly requested = new Set(this.selectedIds);

  readonly cart = signal<CartResponse | null>(null);
  readonly loading = signal(true);
  readonly error = signal('');
  readonly submitting = signal(false);
  readonly submitError = signal('');
  readonly completed = signal(false);
  readonly conflict = signal<CheckoutConflictDetails | null>(null);
  readonly checkoutForm = new FormGroup({
    deliveryAddress: new FormControl('', {
      nonNullable: true,
      validators: [(control) => control.value.trim().length >= 12 ? null : { deliveryAddressLength: true }],
    }),
    payOnDelivery: new FormControl(false, {
      nonNullable: true,
      validators: [Validators.requiredTrue],
    }),
  });
  private readonly selectedCartItems = computed(() =>
    (this.cart()?.items ?? []).filter((line) => this.requested.has(line.productId)),
  );
  readonly items = computed(() =>
    this.selectedCartItems().filter(
      (line): line is CartItem & { unitPrice: number } =>
        line.availability === 'AVAILABLE' && line.unitPrice !== null,
    ),
  );
  readonly unavailableItems = computed(() =>
    this.selectedCartItems().filter((line) => line.availability !== 'AVAILABLE' || line.unitPrice === null),
  );
  readonly hasMissingCartItems = computed(() => this.requested.size > this.selectedCartItems().length);
  readonly total = computed(() => selectedTotal(this.items()));
  readonly issuesByProduct = computed(() => {
    const grouped = new Map<string, CheckoutConflictDetails['items']>();
    for (const issue of this.conflict()?.items ?? []) {
      const issues = grouped.get(issue.productId) ?? [];
      issues.push(issue);
      grouped.set(issue.productId, issues);
    }
    return grouped;
  });
  readonly hasUnavailableSelection = computed(() => this.requested.size > this.items().length);
  readonly cartHistoryState = this.selectedIds ? { selectedProductIds: this.selectedIds } : undefined;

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

  confirmOrder(): void {
    const items = this.items();
    if (this.checkoutForm.invalid || this.loading() || this.error() || this.submitting()
      || this.completed() || this.conflict() || this.hasUnavailableSelection() || items.length === 0) {
      return;
    }
    const state = this.location.getState() as { checkoutId?: unknown } | null;
    const savedCheckoutId = state?.checkoutId;
    const checkoutId =
      typeof savedCheckoutId === 'string' && savedCheckoutId.trim().length > 0
        ? savedCheckoutId
        : crypto.randomUUID();
    if (checkoutId !== savedCheckoutId) {
      this.location.replaceState(this.location.path(true), '', { ...state, checkoutId });
    }
    this.submitError.set('');
    this.submitting.set(true);
    this.orderService.createOrder({
      checkoutId,
      items: items.map(({ productId, quantity, unitPrice }) => ({ productId, quantity, reviewedUnitPrice: unitPrice })),
      deliveryAddress: this.checkoutForm.controls.deliveryAddress.value.trim(),
      paymentMethod: 'PAY_ON_DELIVERY',
    }).pipe(
      finalize(() => this.submitting.set(false)),
    ).subscribe({
      next: (response) => {
        this.completed.set(true);
        void this.router.navigate(['/shop/orders'], {
          replaceUrl: true,
          state: { checkoutId, cartCleanupFailed: response.cartCleanupFailed },
        });
      },
      error: (error: unknown) => {
        this.submitError.set(cartErrorMessage(error, 'We could not submit your order. Try again.'));
        if (error instanceof HttpErrorResponse && error.status === 409) {
          const details = error.error?.details;
          this.conflict.set(Array.isArray(details?.items) ? details : { items: [] });
        }
      },
    });
  }
}
