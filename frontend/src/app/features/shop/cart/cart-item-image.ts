import { Component, computed, inject, input, signal } from '@angular/core';
import { toObservable, toSignal } from '@angular/core/rxjs-interop';
import { catchError, distinctUntilChanged, map, of, startWith, switchMap } from 'rxjs';
import { CartItemResponse } from '../../../core/models/cart';
import { MediaService } from '../../../core/services/media.service';

@Component({
  selector: 'app-cart-item-image',
  template: `
    @if (displayUrl(); as url) {
      <img [src]="url" alt="" loading="lazy" (error)="failedUrl.set(url)" />
    } @else {
      <span class="image-placeholder" aria-hidden="true">{{ item().name }}</span>
    }
  `,
  styles: `
    :host {
      display: grid;
      place-items: center;
      width: var(--cart-image-size, 88px);
      aspect-ratio: 1;
      flex: none;
      overflow: hidden;
      border: 1px solid var(--mat-sys-outline-variant);
      border-radius: var(--mat-sys-corner-medium);
      background: var(--mat-sys-surface-container-highest);
      color: var(--mat-sys-on-surface-variant);
    }

    img {
      display: block;
      width: 100%;
      height: 100%;
      object-fit: cover;
    }

    .image-placeholder {
      display: -webkit-box;
      margin: 0 6px;
      overflow: hidden;
      overflow-wrap: anywhere;
      -webkit-box-orient: vertical;
      -webkit-line-clamp: 3;
      font: var(--mat-sys-label-medium);
      text-align: center;
    }
  `,
})
export class CartItemImage {
  private readonly media = inject(MediaService);
  readonly item = input.required<CartItemResponse>();
  readonly failedUrl = signal<string | null>(null);

  private readonly imageUrl = toSignal(toObservable(this.item).pipe(
    distinctUntilChanged((previous, current) =>
      previous.productId === current.productId &&
      (previous.availability === 'DELETED') === (current.availability === 'DELETED') &&
      (previous.mediaIds?.join() ?? null) === (current.mediaIds?.join() ?? null),
    ),
    switchMap(({ productId, mediaIds, availability }) => {
      if (availability === 'DELETED' || mediaIds?.length === 0) {
        return of(null);
      }

      return this.media.getProductImages(productId).pipe(
        map((response) => this.media.getPrimaryProductImageUrl(response, mediaIds)),
        catchError(() => of(null)),
        startWith(null),
      );
    }),
  ), { initialValue: null });

  readonly displayUrl = computed(() => this.imageUrl() === this.failedUrl() ? null : this.imageUrl());
}
