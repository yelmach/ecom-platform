import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { OrderPage } from './orderPage';

describe('Checkout confirmation', () => {
  it('loads saved seller orders using the checkout reference in history state', async () => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([{ path: 'shop/orders', component: OrderPage }]),
      ],
    });
    const harness = await RouterTestingHarness.create();
    const router = TestBed.inject(Router);
    await router.navigateByUrl('/shop/orders', { state: { checkoutId: 'checkout-id' } });
    expect(router.url).toBe('/shop/orders');
    const http = TestBed.inject(HttpTestingController);
    const item = { productId: 'mouse', productName: 'Mouse', quantity: 2, unitPrice: 10, quantityTotalPrice: 20 };
    http.expectOne({ method: 'GET', url: '/orders?checkoutId=checkout-id' }).flush({
      orders: [{ orderId: 'saved-order', status: 'CONFIRMED', items: [item], totalAmount: 20 }],
      items: [item],
      totalAmount: 20,
      deliveryAddress: '12 Example Street',
      paymentMethod: 'PAY_ON_DELIVERY',
      cartCleanupFailed: false,
    });
    harness.detectChanges();

    const text = harness.routeNativeElement?.textContent;
    expect(text).toContain('Mouse');
    expect(text).toContain('12 Example Street');
    expect(text).toContain('Pay on Delivery');
    http.verify();
  });
});
