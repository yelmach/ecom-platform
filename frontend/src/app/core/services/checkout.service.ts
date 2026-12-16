import { HttpClient } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Observable } from 'rxjs';
import { CheckoutRequest, CheckoutReviewResponse } from '../models/checkout';

@Injectable({ providedIn: 'root' })
export class CheckoutService {
  private readonly http = inject(HttpClient);

  review(request: CheckoutRequest): Observable<CheckoutReviewResponse> {
    return this.http.post<CheckoutReviewResponse>('/orders', request);
  }
}
