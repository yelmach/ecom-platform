import { CurrencyPipe, DatePipe } from '@angular/common';
import { Component, inject, OnInit, signal } from '@angular/core';
import { MatButton, MatIconButton } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialogClose, MatDialogContent, MatDialogTitle } from '@angular/material/dialog';
import { MatIcon } from '@angular/material/icon';
import { ORDER_STATUS_LABELS, SellerOrder } from '../../../core/models/order';
import { cartErrorMessage } from '../../../core/services/cart.service';
import { OrderService } from '../../../core/services/order.service';

@Component({
  selector: 'app-order-details-dialog',
  imports: [
    CurrencyPipe, DatePipe, MatButton, MatIconButton, MatDialogClose, MatDialogContent, MatDialogTitle, MatIcon,
  ],
  templateUrl: './order-details-dialog.html',
  styleUrl: './order-details-dialog.scss',
})
export class OrderDetailsDialog implements OnInit {
  private readonly service = inject(OrderService);
  readonly orderId: string = inject(MAT_DIALOG_DATA);
  readonly statusLabels = ORDER_STATUS_LABELS;
  readonly order = signal<SellerOrder | null>(null);
  readonly error = signal('');

  ngOnInit(): void {
    this.loadOrder();
  }

  loadOrder(): void {
    this.error.set('');
    this.service.getOrderDetails(this.orderId).subscribe({
      next: (order) => this.order.set(order),
      error: (error: unknown) => this.error.set(cartErrorMessage(error, 'Order details could not be loaded.')),
    });
  }
}
