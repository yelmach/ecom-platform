import { Component, computed, DestroyRef, inject, OnInit, output, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, FormGroup } from '@angular/forms';
import { ROUTER_OUTLET_DATA } from '@angular/router';
import { Product, ProductCategory, ProductFilters } from '../../../core/models/product';
import { ProductService } from '../../../core/services/product.service';
import { CurrencyPipe } from '@angular/common';
import { CdkScrollable } from '@angular/cdk/scrolling';
import { MatButton } from '@angular/material/button';
import { MatIcon } from '@angular/material/icon';
import { MatDialog } from '@angular/material/dialog';
import { catchError, forkJoin, map, of, Subject, takeUntil } from 'rxjs';
import { MediaService } from '../../../core/services/media.service';
import { MatProgressSpinner } from '@angular/material/progress-spinner';
import { ProductDetails } from '../product-details/product-details';
import { FilterSidebar } from '../../../shared/components/filter-sidebar/filter-sidebar';
import { InfiniteScrollDirective } from '../../../shared/directives/infinite-scroll.directive';
import { FilterResetService } from '../../../core/services/filter-reset.service';

@Component({
  selector: 'app-product-list',
  imports: [
    CurrencyPipe, CdkScrollable, MatButton,
    MatIcon, MatProgressSpinner, InfiniteScrollDirective, FilterSidebar,
  ],
  templateUrl: './product-list.html',
  styleUrl: './product-list.scss',
})
export class ProductList implements OnInit {
  private readonly productService = inject(ProductService);
  private readonly mediaService = inject(MediaService);
  private readonly dialog = inject(MatDialog);
  private readonly filterReset = inject(FilterResetService);
  private readonly outletData = inject(ROUTER_OUTLET_DATA, { optional: true });
  private readonly destroyRef = inject(DestroyRef);
  private readonly filtersChanged = new Subject<void>();

  private activeFilters: ProductFilters = {};

  readonly filtersExpanded = computed(() => this.outletData?.() === true);
  readonly filtersApplied = output<void>();

  readonly filtersForm = new FormGroup({
    q: new FormControl('', { nonNullable: true }),
    category: new FormControl('', { nonNullable: true }),
    minPrice: new FormControl<number | null>(null),
    maxPrice: new FormControl<number | null>(null),
    sort: new FormControl<NonNullable<ProductFilters['sort']>>('newest', { nonNullable: true }),
  });

  readonly categories = signal<ProductCategory[]>([]);
  readonly categoriesFailed = signal(false);
  readonly filterError = signal('');
  readonly loadError = signal(false);

  products = signal<Product[]>([]);
  currentPage = signal(0);
  isLast = signal(false);
  loading = signal(false);

  canLoadMore = computed(() => !this.loading() && !this.isLast() && !this.loadError());

  productImageUrls = signal<Record<string, string>>({});

  ngOnInit(): void {
    this.filterReset.resetRequested$.pipe(takeUntilDestroyed(this.destroyRef)).subscribe(() => this.clearFilters());
    this.loadCategories();
    this.loadProducts();
  }

  loadCategories(): void {
    this.categoriesFailed.set(false);
    this.productService.getCategories().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (categories) => this.categories.set(categories),
      error: () => this.categoriesFailed.set(true),
    });
  }

  applyFilters({ closePanel = true, invalidPrice = false } = {}): void {
    if (invalidPrice) {
      this.filterError.set('Enter a valid price.');
      return;
    }

    const { q, category, minPrice, maxPrice, sort } = this.filtersForm.getRawValue();
    if ([minPrice, maxPrice].some((price) => price !== null && (!Number.isFinite(price) || price < 0))) {
      this.filterError.set('Enter a price of zero or more.');
      return;
    }
    if (minPrice !== null && maxPrice !== null && minPrice > maxPrice) {
      this.filterError.set('Maximum price must be at least the minimum price.');
      return;
    }

    this.filterError.set('');
    this.activeFilters = {
      q: q.trim() || undefined,
      category: category || undefined,
      minPrice: minPrice ?? undefined,
      maxPrice: maxPrice ?? undefined,
      sort: sort === 'newest' ? undefined : sort,
    };
    if (closePanel) {
      this.filtersApplied.emit();
    }
    this.reloadProducts();
  }

  clearFilters(): void {
    this.filtersForm.reset();
    this.applyFilters({ closePanel: false });
  }

  loadProducts(): void {
    if (this.loading() || this.isLast()) return;

    this.loading.set(true);
    this.loadError.set(false);
    this.productService.getAllProduct(this.currentPage(), 20, this.activeFilters).pipe(
      takeUntil(this.filtersChanged),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe({
      next: (page) => {
        this.products.update((current) => [...current, ...page.content]);
        this.loadProductImageUrls(page.content);
        this.isLast.set(page.page.number + 1 >= page.page.totalPages);
        this.currentPage.set(page.page.number + 1);
        this.loading.set(false);
      },
      error: () => {
        this.loadError.set(true);
        this.loading.set(false);
      },
    });
  }

  categoryLabel(category: string | null | undefined): string {
    return category ? this.categories().find((option) => option.id === category)?.label ?? '' : 'Uncategorized';
  }

  openProductDetails(product: Product): void {
    this.dialog.open(ProductDetails, {
      data: product,
      width: '550px',
    });
  }

  getProductImageUrl(product: Product): string {
    return (
      this.productImageUrls()[product.id] ??
      `https://placehold.co/300x200/222/666?text=${product.name}`
    );
  }

  private reloadProducts(): void {
    this.filtersChanged.next();
    this.products.set([]);
    this.productImageUrls.set({});
    this.currentPage.set(0);
    this.isLast.set(false);
    this.loading.set(false);
    this.loadProducts();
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

    forkJoin(requests).pipe(
      takeUntil(this.filtersChanged),
      takeUntilDestroyed(this.destroyRef),
    ).subscribe((results) => {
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
