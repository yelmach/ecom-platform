import { CurrencyPipe, DecimalPipe } from '@angular/common';
import { Component, DestroyRef, inject, OnInit, signal } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { MatButton } from '@angular/material/button';
import { SellerOrderAnalytics } from '../../../core/models/order';
import { OrderService } from '../../../core/services/order.service';

@Component({
  selector: 'app-seller-analytics',
  imports: [CurrencyPipe, DecimalPipe, MatButton],
  templateUrl: './seller-analytics.html',
  styleUrl: './seller-analytics.scss',
})
export class SellerAnalytics implements OnInit {
  private readonly orderService = inject(OrderService);
  private readonly destroyRef = inject(DestroyRef);
  readonly analytics = signal<SellerOrderAnalytics | null>(null);
  readonly loadError = signal(false);

  ngOnInit(): void {
    this.loadAnalytics();
  }

  loadAnalytics(): void {
    this.loadError.set(false);
    this.orderService.getSellerAnalytics().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: (analytics) => this.analytics.set(analytics),
      error: () => this.loadError.set(true),
    });
  }
}
