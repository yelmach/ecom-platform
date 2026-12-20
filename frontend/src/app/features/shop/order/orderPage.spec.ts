import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { OrderPage } from './orderPage';

describe('Order history', () => {
  const keyboard = { productId: 'keyboard', productName: 'Keyboard', quantity: 1, unitPrice: 50, quantityTotalPrice: 50 };
  const mouse = { productId: 'mouse', productName: 'Mouse', quantity: 2, unitPrice: 10, quantityTotalPrice: 20 };
  const cable = { productId: 'cable', productName: 'Cable', quantity: 1, unitPrice: 5, quantityTotalPrice: 5 };
  const sellerA = {
    orderId: 'order-a', sellerId: 'seller-a', status: 'IN_PROCESS', createdAt: '2026-01-01T10:00:00Z',
    items: [keyboard, mouse], totalAmount: 70,
  };
  const sellerB = { ...sellerA, orderId: 'order-b', sellerId: 'seller-b', items: [cable], totalAmount: 5 };

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([
          { path: 'shop/orders', component: OrderPage },
          { path: 'seller/orders', component: OrderPage, data: { sellerView: true } },
        ]),
      ],
    });
  });

  it('renders separate seller sections and appends the next page', async () => {
    const harness = await RouterTestingHarness.create('/shop/orders');
    const http = TestBed.inject(HttpTestingController);
    http.expectOne({ method: 'GET', url: '/orders?page=0&size=20' }).flush({
      content: [sellerA], page: { number: 0, size: 20, totalPages: 2, totalElements: 21 },
    });
    harness.detectChanges();

    harness.routeNativeElement!.querySelector<HTMLButtonElement>('button')!.click();
    http.expectOne({ method: 'GET', url: '/orders?page=1&size=20' }).flush({
      content: [sellerB], page: { number: 1, size: 20, totalPages: 2, totalElements: 21 },
    });
    harness.detectChanges();

    const [first, second] = harness.routeNativeElement!.querySelectorAll('.seller-order');
    expect(first.getAttribute('aria-labelledby')).toBe('order-order-a');
    expect(second.getAttribute('aria-labelledby')).toBe('order-order-b');
    expect(first.textContent).toContain('Keyboard');
    expect(first.textContent).toContain('Mouse');
    expect(first.textContent).not.toContain('Cable');
    expect(second.textContent).toContain('Cable');
    expect(harness.routeNativeElement!.querySelector('button')).toBeNull();
    http.verify();
  });

  it('shows checkout feedback while loading history without the checkout reference', async () => {
    const harness = await RouterTestingHarness.create();
    await TestBed.inject(Router).navigateByUrl('/shop/orders', {
      state: { orderPlaced: true, cartCleanupFailed: true },
    });
    harness.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne({ method: 'GET', url: '/orders?page=0&size=20' }).flush({
      content: [sellerA], page: { number: 0, size: 20, totalPages: 1, totalElements: 1 },
    });
    harness.detectChanges();

    expect(harness.routeNativeElement!.textContent).toContain('Order placed successfully.');
    expect(harness.routeNativeElement!.textContent).toContain('Some purchased items may still be in your cart.');
    http.verify();
  });
});
