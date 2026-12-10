import { CurrencyPipe, Location } from '@angular/common';
import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { MatButton } from '@angular/material/button';
import { MatIcon } from '@angular/material/icon';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { finalize, map, Observable, switchMap } from 'rxjs';
import { Cart, CartItemResponse } from '../../../core/models/cart';
import { CartService, cartErrorMessage } from '../../../core/services/cart.service';
import { CartItemImage } from './cart-item-image';

@Component({
  selector: 'app-cart-page',
  imports: [CurrencyPipe, MatButton, MatIcon, RouterLink, CartItemImage],
  templateUrl: './cart-page.html',
  styleUrl: './cart-page.scss',
})
export class CartPage implements OnInit {
  private readonly cartService = inject(CartService);
  private readonly navigationState = inject(Location).getState() as { productIds?: string[] } | null;
  readonly review = inject(ActivatedRoute).snapshot.data['review'] === true;
  readonly reviewIds = new Set(this.review ? this.navigationState?.productIds : []);
  readonly cart = signal<Cart | null>(null);
  readonly excludedIds = signal(new Set<string>());
  readonly loading = signal(false);
  readonly error = signal('');

  readonly selected = computed(() => (this.cart()?.items ?? []).filter((line) =>
    line.availability === 'AVAILABLE' && (this.review
      ? this.reviewIds.has(line.productId)
      : !this.excludedIds().has(line.productId)),
  ));
  readonly selectedTotal = computed(() => this.selected().reduce(
    (cents, line) => cents + Math.round((line.subtotal ?? 0) * 100), 0,
  ) / 100);
  readonly checkoutState = computed(() => ({ productIds: this.selected().map((line) => line.productId) }));

  ngOnInit(): void {
    this.load();
  }

  load(): void {
    this.runRequest(this.cartService.getCart(), 'Could not load your cart. Try again.');
  }

  toggleSelection(productId: string, checked: boolean): void {
    this.excludedIds.update((ids) => {
      const updated = new Set(ids);
      if (checked) {
        updated.delete(productId);
      } else {
        updated.add(productId);
      }
      return updated;
    });
  }

  increaseQuantity(line: CartItemResponse): void {
    if (line.quantity < line.availableQuantity) {
      this.updateQuantity(line.productId, line.quantity + 1);
    }
  }

  decreaseQuantity(line: CartItemResponse): void {
    if (line.quantity > 1 && line.availableQuantity > 0) {
      this.updateQuantity(line.productId, Math.min(line.quantity - 1, line.availableQuantity));
    }
  }

  remove(line: CartItemResponse): void {
    this.runRequest(this.cartService.removeItem(line.productId).pipe(
      switchMap(() => this.cartService.getCart()),
    ), 'Could not complete the request. Refresh your cart to check the result.');
  }

  clear(): void {
    this.runRequest(this.cartService.clearCart().pipe(
      map(() => ({ items: [], totalAmount: 0 })),
    ), 'Could not clear your cart. Try again.');
  }

  availabilityMessage(line: CartItemResponse): string {
    switch (line.availability) {
      case 'DELETED': return 'This product has been removed from the shop.';
      case 'OUT_OF_STOCK': return 'Out of stock.';
      case 'INSUFFICIENT_STOCK': return `Only ${line.availableQuantity} in stock. Lower the quantity to check out.`;
      default: return '';
    }
  }

  private updateQuantity(productId: string, quantity: number): void {
    this.runRequest(this.cartService.setQuantity(productId, quantity), 'Could not update the quantity. Try again.');
  }

  private runRequest(request: Observable<Cart>, fallback: string): void {
    if (this.loading()) {
      return;
    }
    this.loading.set(true);
    this.error.set('');
    request.pipe(
      finalize(() => this.loading.set(false)),
    ).subscribe({
      next: (cart) => {
        this.cart.set(cart);
        this.excludedIds.update((ids) => new Set(cart.items.filter((line) => ids.has(line.productId))
          .map((line) => line.productId)));
      },
      error: (error) => this.error.set(cartErrorMessage(error, fallback)),
    });
  }
}
