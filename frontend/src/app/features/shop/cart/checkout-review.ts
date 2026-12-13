import { CurrencyPipe } from '@angular/common';
import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { MatButton } from '@angular/material/button';
import { MatIcon } from '@angular/material/icon';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { CartService, cartErrorMessage, selectedTotal } from '../../../core/services/cart.service';
import { CartSnapshot } from '../../../core/models/cart';

@Component({
  selector: 'app-checkout-review',
  imports: [CurrencyPipe, MatButton, MatIcon, RouterLink],
  templateUrl: './checkout-review.html',
  styleUrl: './cart-page.scss',
})
export class CheckoutReview implements OnInit {
  private readonly cartService = inject(CartService);
  private readonly route = inject(ActivatedRoute);
  private readonly params = toSignal(this.route.queryParamMap, {
    initialValue: this.route.snapshot.queryParamMap,
  });

  readonly cart = signal<CartSnapshot | null>(null);
  readonly loading = signal(true);
  readonly error = signal('');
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
}
