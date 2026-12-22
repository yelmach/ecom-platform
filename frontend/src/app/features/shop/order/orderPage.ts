import { HttpErrorResponse } from '@angular/common/http';
import { CurrencyPipe, DatePipe } from '@angular/common';
import { Component, computed, inject, OnInit, signal } from '@angular/core';
import { FormControl, FormGroup, ReactiveFormsModule } from '@angular/forms';
import { MatButton } from '@angular/material/button';
import { MatDialog } from '@angular/material/dialog';
import { MatTabsModule } from '@angular/material/tabs';
import { ActivatedRoute, Router, RouterLink } from '@angular/router';
import { ORDER_STATUS_LABELS, OrderFilters, OrderStatus, RedoOrderIssue, SellerOrder } from '../../../core/models/order';
import { cartErrorMessage } from '../../../core/services/cart.service';
import { OrderService } from '../../../core/services/order.service';
import { InfiniteScrollDirective } from '../../../shared/directives/infinite-scroll.directive';
import { BuyerAnalytics } from '../buyer-analytics/buyer-analytics';
import { OrderDetailsDialog } from '../order-details/order-details-dialog';
import { SellerAnalytics } from '../seller-analytics/seller-analytics';

@Component({
  selector: 'app-orderPage',
  imports: [
    CurrencyPipe, DatePipe, MatButton, MatTabsModule, ReactiveFormsModule, RouterLink,
    InfiniteScrollDirective, BuyerAnalytics, SellerAnalytics,
  ],
  templateUrl: './orderPage.html',
  styleUrls: ['../cart/cart-page.scss', './orderPage.scss'],
})
export class OrderPage implements OnInit {
  private readonly orderService = inject(OrderService);
  private readonly dialog = inject(MatDialog);
  private readonly router = inject(Router);
  private filters: OrderFilters = { status: 'IN_PROCESS' };
  private readonly navigationState = this.router.currentNavigation()?.extras.info as { orderPlaced?: boolean; cartCleanupFailed?: boolean } | undefined;;
  private nextPage = 0;
  private readonly isLast = signal(false);

  readonly sellerView = inject(ActivatedRoute).snapshot.data['sellerView'] === true;
  readonly orderPlaced = signal(!this.sellerView && this.navigationState?.['orderPlaced'] === true);
  readonly cartCleanupFailed = this.orderPlaced() && this.navigationState?.['cartCleanupFailed'] === true;
  readonly orders = signal<SellerOrder[]>([]);
  readonly selectedStatus = signal<OrderStatus>('IN_PROCESS');
  readonly dateForm = new FormGroup({
    from: new FormControl('', { nonNullable: true }),
    to: new FormControl('', { nonNullable: true }),
  });
  readonly dateError = signal('');
  readonly cancellationError = signal('');
  readonly statusLabels = ORDER_STATUS_LABELS;
  readonly statuses = Object.keys(this.statusLabels) as OrderStatus[];
  readonly updating = signal<Record<string, boolean>>({});
  readonly actionErrors = signal<Record<string, string>>({});
  readonly redoIssues = signal<Record<string, RedoOrderIssue[]>>({});
  readonly loading = signal(false);
  readonly loadError = signal(false);
  readonly canLoadMore = computed(() => !this.loading() && !this.isLast() && !this.loadError());

  ngOnInit(): void {
    this.loadMore();
    if (this.orderPlaced()) {
      setTimeout(() => this.orderPlaced.set(false), 4000);
    }
  }

  openOrderDetails(orderId: string): void {
    this.dialog.open(OrderDetailsDialog, {
      data: orderId,
      width: '550px',
      maxWidth: 'calc(100vw - 24px)',
    });
  }

  selectStatus(status: OrderStatus): void {
    if (this.selectedStatus() === status) return;

    this.cancellationError.set('');
    this.selectedStatus.set(status);
    this.filters = { ...this.filters, status };
    this.reloadOrders();
  }

  applyDates(): void {
    const { from, to } = this.dateForm.getRawValue();
    if (from && to && from > to) {
      this.dateError.set('End date must be on or after the start date.');
      return;
    }

    const createdFrom = from ? new Date(`${from}T00:00:00`) : null;
    const createdBefore = to ? new Date(`${to}T00:00:00`) : null;
    if ((createdFrom && Number.isNaN(createdFrom.getTime()))
      || (createdBefore && Number.isNaN(createdBefore.getTime()))) {
      this.dateError.set('Enter a valid date.');
      return;
    }
    if (createdBefore) {
      createdBefore.setDate(createdBefore.getDate() + 1);
    }

    this.dateError.set('');
    this.cancellationError.set('');
    this.filters = { status: this.selectedStatus() };
    if (createdFrom) this.filters.createdFrom = createdFrom.toISOString();
    if (createdBefore) this.filters.createdBefore = createdBefore.toISOString();
    this.reloadOrders();
  }

  clearDates(): void {
    this.dateForm.reset();
    this.applyDates();
  }

  updateStatus(orderId: string, status: Exclude<OrderStatus, 'IN_PROCESS'>): void {
    if (this.updating()[orderId]) return;

    this.cancellationError.set('');
    this.updating.update((pending) => ({ ...pending, [orderId]: true }));
    this.actionErrors.update((errors) => ({ ...errors, [orderId]: '' }));
    this.orderService.updateStatus(orderId, status).subscribe({
      next: (updated) => {
        this.updating.update((pending) => ({ ...pending, [orderId]: false }));
        if (this.selectedStatus() === updated.status) {
          this.reloadOrders();
        } else {
          this.selectStatus(updated.status);
        }
      },
      error: (error: unknown) => {
        this.updating.update((pending) => ({ ...pending, [orderId]: false }));
        const message = cartErrorMessage(error, 'The order status could not be updated. Try again.');
        if (error instanceof HttpErrorResponse && error.status === 409
          && error.error?.details?.orderStatus === 'CANCELLED') {
          this.cancellationError.set(message);
          setTimeout(() => this.cancellationError.set(''), 4000);
          this.reloadOrders();
          return;
        }

        this.actionErrors.update((errors) => ({ ...errors, [orderId]: message }));
        if (error instanceof HttpErrorResponse && [0, 409, 503].includes(error.status)) {
          this.reloadOrders();
        }
      },
    });
  }

  redoOrder(orderId: string): void {
    if (this.updating()[orderId]) return;

    this.updating.update((pending) => ({ ...pending, [orderId]: true }));
    this.actionErrors.update((errors) => ({ ...errors, [orderId]: '' }));
    this.redoIssues.update((issues) => ({ ...issues, [orderId]: [] }));
    this.orderService.redoOrder(orderId).subscribe({
      next: () => {
        this.updating.update((pending) => ({ ...pending, [orderId]: false }));
        void this.router.navigate(['/shop/cart']);
      },
      error: (error: unknown) => {
        this.updating.update((pending) => ({ ...pending, [orderId]: false }));
        const message = cartErrorMessage(error, 'The order items could not be added to your cart. Try again.');
        this.actionErrors.update((errors) => ({ ...errors, [orderId]: message }));
        if (error instanceof HttpErrorResponse && Array.isArray(error.error?.details?.items)) {
          this.redoIssues.update((issues) => ({ ...issues, [orderId]: error.error.details.items }));
        }
      },
    });
  }

  removeFromHistory(orderId: string): void {
    if (this.updating()[orderId]) return;

    this.updating.update((pending) => ({ ...pending, [orderId]: true }));
    this.actionErrors.update((errors) => ({ ...errors, [orderId]: '' }));
    this.redoIssues.update((issues) => ({ ...issues, [orderId]: [] }));
    this.orderService.removeFromHistory(orderId).subscribe({
      next: () => {
        this.updating.update((pending) => ({ ...pending, [orderId]: false }));
        this.reloadOrders();
      },
      error: (error: unknown) => {
        this.updating.update((pending) => ({ ...pending, [orderId]: false }));
        const message = cartErrorMessage(error, 'The order could not be removed from history. Try again.');
        this.actionErrors.update((errors) => ({ ...errors, [orderId]: message }));
      },
    });
  }

  private reloadOrders(): void {
    this.nextPage = 0;
    this.orders.set([]);
    this.isLast.set(false);
    this.loading.set(false);
    this.loadMore();
  }

  loadMore(): void {
    if (this.loading() || this.isLast()) return;

    this.loading.set(true);
    this.loadError.set(false);
    this.orderService.getOrders(this.nextPage, 20, this.filters).subscribe({
      next: ({ content, page }) => {
        this.orders.update((orders) => page.number === 0 ? content : [...orders, ...content]);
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
