import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Cart } from '../models/cart';

@Injectable({ providedIn: 'root' })
export class CartService {
  private readonly http = inject(HttpClient);

  getCart() {
    return this.http.get<Cart>('/cart');
  }

  addItem(productId: string, quantity = 1) {
    return this.http.post<Cart>('/cart/items', { productId, quantity });
  }

  setQuantity(productId: string, quantity: number) {
    return this.http.patch<Cart>(`/cart/items/${(productId)}`, { quantity });
  }

  removeItem(productId: string) {
    return this.http.delete<void>(`/cart/items/${(productId)}`);
  }

  clearCart() {
    return this.http.delete<void>('/cart');
  }
}

export function cartErrorMessage(error: HttpErrorResponse, fallback: string): string {
  return error.error?.message || fallback;
}
