import { CurrencyPipe, DecimalPipe, TitleCasePipe } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { MatButton } from '@angular/material/button';
import { BuyerOrderAnalytics } from '../../../core/models/order';
import { OrderService } from '../../../core/services/order.service';

@Component({
  selector: 'app-buyer-analytics',
  imports: [CurrencyPipe, DecimalPipe, TitleCasePipe, MatButton],
  templateUrl: './buyer-analytics.html',
  styleUrl: './buyer-analytics.scss',
})
export class BuyerAnalytics implements OnInit {
  private readonly orderService = inject(OrderService);
  readonly analytics = signal<BuyerOrderAnalytics | null>(null);
  readonly loadError = signal(false);

  ngOnInit(): void {
    this.loadAnalytics();
  }

  loadAnalytics(): void {
    this.loadError.set(false);
    this.orderService.getBuyerAnalytics().subscribe({
      next: (analytics) => this.analytics.set(analytics),
      error: () => this.loadError.set(true),
    });
  }
}
