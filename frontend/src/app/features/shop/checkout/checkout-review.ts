import { CurrencyPipe } from '@angular/common';
import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButton } from '@angular/material/button';
import { MatCheckbox } from '@angular/material/checkbox';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatIcon } from '@angular/material/icon';
import { MatInput } from '@angular/material/input';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { CartService, cartErrorMessage, selectedTotal } from '../../../core/services/cart.service';
import { CartResponse } from '../../../core/models/cart';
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
  private readonly route = inject(ActivatedRoute);
  private readonly params = toSignal(this.route.queryParamMap, {
    initialValue: this.route.snapshot.queryParamMap,
  });

  readonly cart = signal<CartResponse | null>(null);
  readonly loading = signal(true);
  readonly error = signal('');
  readonly submitting = signal(false);
  readonly submitError = signal('');
  readonly confirmation = signal('');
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
  readonly requested = computed(() => new Set(this.params().getAll('item')));
  readonly items = computed(() => {
    const requested = this.requested();
    return (this.cart()?.items ?? []).filter(
      (line) => line.availability === 'AVAILABLE' && requested.has(line.productId),
    );
  });
  readonly total = computed(() => selectedTotal(this.items()));
  readonly hasUnavailableSelection = computed(() => this.requested().size > this.items().length);
  readonly returnItems = computed(() => [...this.requested()]);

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
        || this.confirmation() || this.hasUnavailableSelection() || items.length === 0) {
      return;
    }
    this.submitError.set('');
    this.submitting.set(true);
    this.orderService.createOrder({
      items: items.map(({ productId, quantity }) => ({ productId, quantity })),
      deliveryAddress: this.checkoutForm.controls.deliveryAddress.value.trim(),
      paymentMethod: 'PAY_ON_DELIVERY',
    }).pipe(
      finalize(() => this.submitting.set(false)),
    ).subscribe({
      next: ({ message }) => this.confirmation.set(message),
      error: (error: unknown) => this.submitError.set(cartErrorMessage(error, 'We could not submit your order. Try again.')),
    });
  }
}
