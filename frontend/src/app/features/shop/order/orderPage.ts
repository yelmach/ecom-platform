import { CurrencyPipe, DatePipe } from '@angular/common';
import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { MatButton } from '@angular/material/button';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { SellerOrder } from '../../../core/models/order';
import { OrderService } from '../../../core/services/order.service';
import { InfiniteScrollDirective } from '../../../shared/directives/infinite-scroll.directive';

@Component({
  selector: 'app-orderPage',
  imports: [CurrencyPipe, DatePipe, MatButton, RouterLink, InfiniteScrollDirective],
  templateUrl: './orderPage.html',
  styleUrls: ['../cart/cart-page.scss', './orderPage.scss'],
})
export class OrderPage implements OnInit {
  private readonly orderService = inject(OrderService);
  private readonly navigationState = inject(Router).currentNavigation()?.extras.state;
  private nextPage = 0;
  private readonly isLast = signal(false);

  readonly sellerView = inject(ActivatedRoute).snapshot.data['sellerView'] === true;
  readonly orderPlaced = signal(!this.sellerView && this.navigationState?.['orderPlaced'] === true);
  readonly cartCleanupFailed = this.orderPlaced() && this.navigationState?.['cartCleanupFailed'] === true;
  readonly orders = signal<SellerOrder[]>([]);
  readonly loading = signal(false);
  readonly loadError = signal(false);
  readonly canLoadMore = computed(() => !this.loading() && !this.isLast() && !this.loadError());

  ngOnInit(): void {
    this.loadMore();
    if (this.orderPlaced()) {
      setTimeout(() => this.orderPlaced.set(false), 4000);
    }
  }

  loadMore(): void {
    if (this.loading() || this.isLast()) return;

    this.loading.set(true);
    this.loadError.set(false);
    this.orderService.getOrders(this.nextPage, 20).subscribe({
      next: ({ content, page }) => {
        this.orders.update((orders) => [...orders, ...content]);
        this.nextPage = page.number + 1;
        this.isLast.set(this.nextPage >= page.totalPages);
        this.loading.set(false);
      },
      error: () => {
        this.loadError.set(true);
        this.loading.set(false);
      },
    });
  }
}
