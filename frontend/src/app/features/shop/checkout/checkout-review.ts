import { CurrencyPipe, Location } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButton } from '@angular/material/button';
import { MatCheckbox } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIcon } from '@angular/material/icon';
import { MatInput } from '@angular/material/input';
import { RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { CartService, cartErrorMessage, selectedTotal } from '../../../core/services/cart.service';
import { CartItem, CartResponse, readSelectedProductIds } from '../../../core/models/cart';
import { CheckoutConflictDetails, CreateOrderResponse } from '../../../core/models/order';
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
  private readonly selectedIds = readSelectedProductIds(this.location.getState());
  private readonly requested = new Set(this.selectedIds);

  readonly cart = signal<CartResponse | null>(null);
  readonly loading = signal(true);
  readonly error = signal('');
  readonly submitting = signal(false);
  readonly submitError = signal('');
  readonly confirmation = signal<CreateOrderResponse | null>(null);
  readonly conflict = signal<CheckoutConflictDetails | null>(null);
  readonly checkoutForm = new FormGroup({
    deliveryAddress: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.pattern(/\S/), Validators.minLength(12)],
    }),
    payOnDelivery: new FormControl(false, {
      nonNullable: true,
      validators: [Validators.requiredTrue],
    }),
  });
  readonly items = computed(() =>
    (this.cart()?.items ?? []).filter(
      (line): line is CartItem & { unitPrice: number } =>
        line.availability === 'AVAILABLE' && line.unitPrice !== null && this.requested.has(line.productId),
    ),
  );
  readonly displayItems = computed(() => this.confirmation()?.items ?? this.items());
  readonly total = computed(() => this.confirmation()?.totalAmount ?? selectedTotal(this.items()));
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
      || this.confirmation() || this.conflict() || this.hasUnavailableSelection() || items.length === 0) {
      return;
    }
    const state = this.location.getState() as { checkoutId?: unknown } | null;
    const savedCheckoutId = state?.checkoutId;
    const checkoutId =
      typeof savedCheckoutId === 'string' && savedCheckoutId.trim().length > 0
        ? savedCheckoutId
        : crypto.randomUUID();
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
      next: (response) => this.confirmation.set(response),
      error: (error: unknown) => {
        this.submitError.set(cartErrorMessage(error, 'We could not submit your order. Try again.'));
        if (error instanceof HttpErrorResponse && error.status === 409 && Array.isArray(error.error?.details?.items)) {
          this.conflict.set(error.error.details);
        }
      },
    });
  }
}
