import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { CreateOrderRequest, CreateOrderResponse, SellerOrder } from '../models/order';
import { Page } from '../models/product';

@Injectable({ providedIn: 'root' })
export class OrderService {
  private readonly http = inject(HttpClient);

  createOrder(request: CreateOrderRequest): Observable<CreateOrderResponse> {
    return this.http.post<CreateOrderResponse>('/orders/checkout', request);
  }

  getOrders(page: number, size: number): Observable<Page<SellerOrder>> {
    return this.http.get<Page<SellerOrder>>('/orders', { params: { page, size } });
  }
}
