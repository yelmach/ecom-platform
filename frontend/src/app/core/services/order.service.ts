import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { CreateOrderRequest, CreateOrderResponse } from '../models/order';

@Injectable({ providedIn: 'root' })
export class OrderService {
  private readonly http = inject(HttpClient);

  createOrder(request: CreateOrderRequest): Observable<CreateOrderResponse> {
    return this.http.post<CreateOrderResponse>('/orders/checkout', request);
  }

  getOrder(checkoutId: string): Observable<CreateOrderResponse> {
    return this.http.get<CreateOrderResponse>(`/orders`, { params: { checkoutId } });
  }
}
