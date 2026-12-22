import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { BuyerOrderAnalytics, CreateOrderRequest, CreateOrderResponse, OrderFilters, OrderStatus, SellerOrder, SellerOrderAnalytics } from '../models/order';
import { Page } from '../models/product';

@Injectable({ providedIn: 'root' })
export class OrderService {
  private readonly http = inject(HttpClient);

  createOrder(request: CreateOrderRequest): Observable<CreateOrderResponse> {
    return this.http.post<CreateOrderResponse>('/orders/checkout', request);
  }

  updateStatus(orderId: string, status: Exclude<OrderStatus, 'IN_PROCESS'>): Observable<SellerOrder> {
    return this.http.patch<SellerOrder>(`/orders/status`, { status , orderId });
  }

  removeFromHistory(orderId: string): Observable<void> {
    return this.http.delete<void>(`/orders/${orderId}`);
  }

  redoOrder(orderId: string): Observable<void> {
    return this.http.post<void>(`/orders/${orderId}/redo`, null);
  }

  getOrderDetails(orderId: string): Observable<SellerOrder> {
    return this.http.get<SellerOrder>(`/orders/${orderId}`);
  }

  getBuyerAnalytics(): Observable<BuyerOrderAnalytics> {
    return this.http.get<BuyerOrderAnalytics>('/orders/analytics');
  }

  getSellerAnalytics(): Observable<SellerOrderAnalytics> {
    return this.http.get<SellerOrderAnalytics>('/orders/analytics');
  }

  getOrders(page: number, size: number, filters: OrderFilters): Observable<Page<SellerOrder>> {
    return this.http.get<Page<SellerOrder>>('/orders', { params: { page, size, ...filters } });
  }
}
