import { AsyncPipe, CurrencyPipe, Location } from '@angular/common';
import { Component, computed, inject, linkedSignal, OnInit, signal } from '@angular/core';
import { MatButton } from '@angular/material/button';
import { MatIcon } from '@angular/material/icon';
import { RouterLink } from '@angular/router';
import { catchError, finalize, map, Observable, of } from 'rxjs';
import {CartService, cartErrorMessage, selectedTotal } from '../../../core/services/cart.service';
import { MediaService } from '../../../core/services/media.service';
import { CartImageRequest, CartItem, CartResponse, readSelectedProductIds } from '../../../core/models/cart';

@Component({
  selector: 'app-cart-page',
  imports: [AsyncPipe, CurrencyPipe, MatButton, MatIcon, RouterLink],
  templateUrl: './cart-page.html',
  styleUrl: './cart-page.scss',
})
export class CartPage implements OnInit {
  private readonly cartService = inject(CartService);
  private readonly mediaService = inject(MediaService);
  private readonly location = inject(Location);
  private readonly excluded = signal<ReadonlySet<string>>(new Set());

  readonly cart = signal<CartResponse | null>(null);
  readonly failedImages = signal<ReadonlySet<string>>(new Set());
  readonly itemImages = linkedSignal<CartResponse | null, Map<string, CartImageRequest>>({
    source: this.cart,
    computation: (cart, previous) => {
      const images = new Map<string, CartImageRequest>();
      for (const { productId, availability, mediaIds } of cart?.items ?? []) {
        if (availability === 'DELETED' || mediaIds?.length === 0) continue;

        const mediaKey = JSON.stringify(mediaIds ?? null);
        const existing = previous?.value.get(productId);
        images.set(productId, existing?.mediaKey === mediaKey ? existing : {
          mediaKey,
          url: this.mediaService.getProductImages(productId).pipe(
            map((response) => this.mediaService.getPrimaryProductImageUrl(response, mediaIds)),
            catchError(() => of(null)),
          ),
        });
      }
      return images;
    },
  });
  readonly loading = signal(true);
  readonly saving = signal(false);
  readonly loadError = signal('');
  readonly actionError = signal('');
  readonly selected = computed(() =>
    (this.cart()?.items ?? []).filter((line) => this.isSelected(line)),
  );
  readonly selectedIds = computed(() => this.selected().map((line) => line.productId));
  readonly total = computed(() => selectedTotal(this.selected()));

  ngOnInit(): void {
    this.load();
  }

  load(): void {
    this.loading.set(true);
    this.loadError.set('');
    this.cartService.getCart().pipe(
      finalize(() => this.loading.set(false)),
    ).subscribe({
      next: (cart) => this.show(cart),
      error: (error: unknown) => {
        this.cart.set(null);
        this.loadError.set(cartErrorMessage(error, 'We could not load your cart.'));
      },
    });
  }

  isSelected(line: CartItem): boolean {
    return line.availability === 'AVAILABLE' && !this.excluded().has(line.productId);
  }

  setSelected(line: CartItem, checked: boolean): void {
    if (line.availability !== 'AVAILABLE') return;
    this.excluded.update((current) => {
      const next = new Set(current);
      if (checked) next.delete(line.productId);
      else next.add(line.productId);
      return next;
    });
    this.location.replaceState(this.location.path(true), '', {
      ...(this.location.getState() as Record<string, unknown>),
      selectedProductIds: this.selectedIds(),
    });
  }

  decreaseQuantity(line: CartItem): void {
    if (line.quantity <= 1 || line.availableQuantity === 0) {
      this.remove(line);
      return;
    }
    const quantity = Math.min(line.quantity - 1, line.availableQuantity);
    this.save(this.cartService.setQuantity(line.productId, quantity));
  }

  increaseQuantity(line: CartItem): void {
    if (line.quantity >= line.availableQuantity) return;
    this.save(this.cartService.setQuantity(line.productId, line.quantity + 1));
  }

  remove(line: CartItem): void {
    this.save(this.cartService.remove(line.productId));
  }

  clear(): void {
    this.save(this.cartService.clearCart());
  }

  hideFailedImage(url: string): void {
    this.failedImages.update((images) => new Set(images).add(url));
  }

  private save(request: Observable<void>): void {
    if (this.saving() || this.loading()) return;
    this.actionError.set('');
    this.saving.set(true);
    request.pipe(
      finalize(() => this.saving.set(false)),
    ).subscribe({
      next: () => this.load(),
      error: (error: unknown) => {
        this.actionError.set(cartErrorMessage(error, 'We could not update your cart. Try again.'));
      },
    });
  }

  private show(cart: CartResponse): void {
    if (this.cart() === null) {
      const selectedIds = readSelectedProductIds(this.location.getState());
      if (selectedIds) {
        const wanted = new Set(selectedIds);
        this.excluded.set(new Set(cart.items.filter((line) => !wanted.has(line.productId))
          .map((line) => line.productId)));
      }
    }

    this.cart.set(cart);
  }
}
