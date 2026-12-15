import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { CartItem, CartResponse } from '../models/cart';

@Injectable({ providedIn: 'root' })
export class CartService {
  private readonly http = inject(HttpClient);

  getCart(): Observable<CartResponse> {
    return this.http.get<CartResponse>('/cart');
  }

  updateCart(productId: string, quantity: number): Observable<void> {
    return this.http.post<void>('/cart/items', { productId, quantity });
  }

  setQuantity(productId: string, quantity: number): Observable<void> {
    return this.http.patch<void>(this.itemUrl(productId), { quantity });
  }

  remove(productId: string): Observable<void> {
    return this.http.delete<void>(this.itemUrl(productId));
  }

  clearCart(): Observable<void> {
    return this.http.delete<void>('/cart');
  }

  private itemUrl(productId: string): string {
    return `/cart/items/${(productId)}`;
  }
}

export function cartErrorMessage(error: unknown, fallback: string): string {
  if (error instanceof HttpErrorResponse && typeof error.error?.message === 'string') {
    return error.error.message;
  }
  return fallback;
}

export function selectedTotal(lines: CartItem[]): number {
  return lines.reduce((cents, line) => cents + Math.round((line.quantityTotalPrice ?? 0) * 100), 0) / 100;
}
