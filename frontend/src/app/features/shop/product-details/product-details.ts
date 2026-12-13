import { Component, computed, inject, signal, OnInit } from '@angular/core';
import { CurrencyPipe } from '@angular/common';
import { MAT_DIALOG_DATA, MatDialogClose } from '@angular/material/dialog';
import { MatButton, MatIconButton } from '@angular/material/button';
import { MatIcon } from '@angular/material/icon';
import { RouterLink } from '@angular/router';
import { finalize } from 'rxjs';
import { Product } from '../../../core/models/product';
import { AuthService } from '../../../core/services/auth.service';
import { CartService, cartErrorMessage } from '../../../core/services/cart.service';
import { MediaService } from '../../../core/services/media.service';

@Component({
  selector: 'app-product-details',
  imports: [CurrencyPipe, MatButton, MatDialogClose, MatIconButton, MatIcon, RouterLink],
  templateUrl: './product-details.html',
  styleUrl: './product-details.scss',
})
export class ProductDetails implements OnInit {
  private static readonly SWIPE_THRESHOLD_PX = 40;

  private readonly mediaService = inject(MediaService);
  private readonly cart = inject(CartService);
  readonly user = inject(AuthService).currentUser;
  readonly adding = signal(false);
  readonly added = signal(false);
  readonly cartError = signal('');

  product: Product = inject(MAT_DIALOG_DATA);
  readonly placeholderUrl = `https://placehold.co/400x280/222/666?text=${this.product.name}`;
  readonly imageUrls = signal<string[]>([this.placeholderUrl]);
  readonly activeImageIndex = signal(0);
  readonly currentImageUrl = computed(
    () => this.imageUrls()[this.activeImageIndex()] ?? this.placeholderUrl,
  );
  readonly hasMultipleImages = computed(() => this.imageUrls().length > 1);
  private touchStartX: number | null = null;

  ngOnInit(): void {
    this.mediaService.getProductImages(this.product.id).subscribe({
      next: (response) => {
        const orderedImages = this.mediaService.getOrderedProductImages(
          response,
          this.product.mediaIds,
        );
        const urls = orderedImages.map((image) => image.url);

        if (urls.length) {
          this.imageUrls.set(urls);
          this.activeImageIndex.set(0);
        }
      },
      error: () => { },
    });
  }

  addToCart(): void {
    if (this.user()?.role !== 'CLIENT' || this.adding() || this.product.quantity < 1) return;
    this.adding.set(true);
    this.added.set(false);
    this.cartError.set('');
    this.cart.updateCart(this.product.id, 1).pipe(
      finalize(() => this.adding.set(false)),
    ).subscribe({
      next: () => this.added.set(true),
      error: (error: unknown) => this.cartError.set(cartErrorMessage(error, 'We could not add this item. Try again.')),
    });
  }

  previousImage(): void {
    if (!this.hasMultipleImages()) {
      return;
    }

    const length = this.imageUrls().length;
    this.activeImageIndex.update((index) => (index - 1 + length) % length);
  }

  nextImage(): void {
    if (!this.hasMultipleImages()) {
      return;
    }

    const length = this.imageUrls().length;
    this.activeImageIndex.update((index) => (index + 1) % length);
  }

  goToImage(index: number): void {
    if (index < 0 || index >= this.imageUrls().length) {
      return;
    }
    this.activeImageIndex.set(index);
  }

  onTouchStart(event: TouchEvent): void {
    this.touchStartX = event.changedTouches[0]?.clientX ?? null;
  }

  onTouchEnd(event: TouchEvent): void {
    if (this.touchStartX === null || !this.hasMultipleImages()) {
      this.touchStartX = null;
      return;
    }

    const touchEndX = event.changedTouches[0]?.clientX;
    if (touchEndX === undefined) {
      this.touchStartX = null;
      return;
    }

    const deltaX = touchEndX - this.touchStartX;
    if (Math.abs(deltaX) < ProductDetails.SWIPE_THRESHOLD_PX) {
      this.touchStartX = null;
      return;
    }

    if (deltaX > 0) {
      this.previousImage();
    } else {
      this.nextImage();
    }

    this.touchStartX = null;
  }
}
