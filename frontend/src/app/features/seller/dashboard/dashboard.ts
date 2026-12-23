import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { Router, RouterLink } from '@angular/router';
import { CurrencyPipe } from '@angular/common';
import { MatButton, MatIconButton } from '@angular/material/button';
import { MatIcon } from '@angular/material/icon';
import { MatMenuModule } from '@angular/material/menu';
import { MatDialog } from '@angular/material/dialog';
import { catchError, forkJoin, map, of } from 'rxjs';
import { MediaService } from '../../../core/services/media.service';
import { MatProgressSpinner } from '@angular/material/progress-spinner';
import { ProductService } from '../../../core/services/product.service';
import { Product } from '../../../core/models/product';
import { ProductDetails } from '../../shop/product-details/product-details';
import { InfiniteScrollDirective } from '../../../shared/directives/infinite-scroll.directive';

@Component({
  selector: 'app-dashboard',
  imports: [
    CurrencyPipe,
    MatButton,
    MatIconButton,
    MatIcon,
    MatMenuModule,
    MatProgressSpinner,
    InfiniteScrollDirective,
    RouterLink,
  ],
  templateUrl: './dashboard.html',
  styleUrl: './dashboard.scss',
})
export class Dashboard implements OnInit {
  private readonly productService = inject(ProductService);
  private readonly mediaService = inject(MediaService);
  private readonly router = inject(Router);
  private readonly dialog = inject(MatDialog);

  private readonly categoryLabels = toSignal(this.productService.getCategories().pipe(
    map((categories) => new Map(categories.map(({ id, label }) => [id, label]))),
    catchError(() => of(new Map<string, string>())),
  ), { initialValue: new Map<string, string>() });

  products = signal<Product[]>([]);
  productImageUrls = signal<Record<string, string>>({});
  totalProducts = signal(0);
  currentPage = signal(0);
  isLast = signal(false);
  loading = signal(false);

  canLoadMore = computed(() => !this.loading() && !this.isLast());

  ngOnInit(): void {
    this.loadMore();
  }

  loadMore(): void {
    if (this.loading() || this.isLast()) return;

    this.loading.set(true);
    this.productService.getMyProducts(this.currentPage(), 10).subscribe({
      next: (page) => {
        this.products.update((current) => [...current, ...page.content]);
        this.totalProducts.set(page.page.totalElements);
        this.loadProductImageUrls(page.content);
        this.isLast.set(page.page.number + 1 >= page.page.totalPages);
        this.currentPage.update((p) => p + 1);
        this.loading.set(false);
      },
      error: () => {
        this.loading.set(false);
      },
    });
  }

  resetAndReload(): void {
    this.products.set([]);
    this.productImageUrls.set({});
    this.currentPage.set(0);
    this.isLast.set(false);
    this.loadMore();
  }

  openProductDetails(product: Product): void {
    this.dialog.open(ProductDetails, {
      data: product,
      width: '550px',
    });
  }

  editProduct(product: Product): void {
    this.router.navigateByUrl(`/seller/edit/${product.id}`);
  }

  deleteProduct(product: Product): void {
    this.productService.deleteProduct(product.id).subscribe({
      next: () => {
        this.resetAndReload();
      },
      error: (err) => console.error('Failed to delete product', err),
    });
  }

  navigateToCreate(): void {
    this.router.navigateByUrl('/seller/create');
  }

  categoryLabel(category: Product['category']): string {
    return category ? this.categoryLabels().get(category) ?? category : 'Uncategorized';
  }

  getProductImageUrl(product: Product): string {
    return (
      this.productImageUrls()[product.id] ??
      `https://placehold.co/300x200/222/666?text=${product.name}`
    );
  }

  private loadProductImageUrls(products: Product[]): void {
    if (!products.length) {
      return;
    }

    const requests = products.map((product) =>
      this.mediaService.getProductImages(product.id).pipe(
        map((response) => ({
          productId: product.id,
          url: this.mediaService.getPrimaryProductImageUrl(response, product.mediaIds) ?? '',
        })),
        catchError(() => of({ productId: product.id, url: '' })),
      ),
    );

    forkJoin(requests).subscribe((results) => {
      this.productImageUrls.update((current) => {
        const imageMap = { ...current };
        results.forEach((result) => {
          if (result.url) {
            imageMap[result.productId] = result.url;
          } else {
            delete imageMap[result.productId];
          }
        });
        return imageMap;
      });
    });
  }
}
