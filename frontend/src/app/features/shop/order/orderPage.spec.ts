import { OverlayContainer } from '@angular/cdk/overlay';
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
    items: [keyboard, mouse], totalAmount: 70, cancelling: false,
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

  const emptyAnalytics = {
    deliveredOrderCount: 0, totalSpent: 0, topProducts: [], topCategories: [],
  };

  async function openBuyerOrders(): Promise<RouterTestingHarness> {
    const harness = await RouterTestingHarness.create('/shop/orders');
    TestBed.inject(HttpTestingController).expectOne('/orders/analytics').flush(emptyAnalytics);
    return harness;
  }

  it('shows buyer spending and both rankings alongside the order list', async () => {
    const harness = await RouterTestingHarness.create('/shop/orders');
    const http = TestBed.inject(HttpTestingController);
    http.expectOne({ method: 'GET', url: '/orders/analytics' }).flush({
      deliveredOrderCount: 1,
      totalSpent: 70,
      topProducts: [
        { productId: 'mouse', productName: 'Mouse', unitsPurchased: 2, totalSpent: 20 },
        { productId: 'keyboard', productName: 'Keyboard', unitsPurchased: 1, totalSpent: 50 },
      ],
      topCategories: [{ category: 'mouse', unitsPurchased: 2 }],
    });
    http.expectOne('/orders?page=0&size=20&status=IN_PROCESS').flush({
      content: [sellerA], page: { number: 0, size: 20, totalPages: 1, totalElements: 1 },
    });
    harness.detectChanges();

    const view = harness.routeNativeElement!;
    expect(view.querySelector('app-buyer-analytics .spending')?.textContent).toContain('70.00');
    expect(view.querySelector('app-buyer-analytics .ranking')?.textContent).toContain('2 units');
    expect(view.querySelector('app-buyer-analytics .categories')?.textContent).toContain('Mouse');
    expect(view.querySelectorAll('app-buyer-analytics .bar')).toHaveSize(3);
    expect(view.querySelector('app-seller-analytics')).toBeNull();
    expect(view.querySelector('.seller-order')).not.toBeNull();
    http.verify();
  });

  async function openSellerOrders(): Promise<RouterTestingHarness> {
    const harness = await RouterTestingHarness.create('/seller/orders');
    TestBed.inject(HttpTestingController).expectOne('/orders/analytics').flush({
      deliveredOrderCount: 0, revenue: 0, unitsSold: 0, bestSellingProducts: [],
    });
    return harness;
  }

  it('shows seller totals and best-selling products alongside the order list', async () => {
    const harness = await RouterTestingHarness.create('/seller/orders');
    const http = TestBed.inject(HttpTestingController);
    http.expectOne({ method: 'GET', url: '/orders/analytics' }).flush({
      deliveredOrderCount: 1,
      revenue: 70,
      unitsSold: 3,
      bestSellingProducts: [
        { productId: 'mouse', productName: 'Mouse', unitsSold: 2, revenue: 20 },
        { productId: 'keyboard', productName: 'Keyboard', unitsSold: 1, revenue: 50 },
      ],
    });
    http.expectOne('/orders?page=0&size=20&status=IN_PROCESS').flush({
      content: [sellerA], page: { number: 0, size: 20, totalPages: 1, totalElements: 1 },
    });
    harness.detectChanges();

    const view = harness.routeNativeElement!;
    const analytics = view.querySelector('app-seller-analytics')!;
    const [revenue, unitsSold] = analytics.querySelectorAll('.sales-summary dd');
    expect(revenue.textContent).toContain('70.00');
    expect(unitsSold.textContent?.trim()).toBe('3');
    const rows = analytics.querySelectorAll('.ranking li');
    expect(rows[0].textContent).toContain('Mouse');
    expect(rows[0].textContent).toContain('2 units');
    expect(rows[0].querySelector('meter')?.value).toBe(2);
    expect(rows[1].querySelector('meter')?.value).toBe(1);
    expect(view.querySelector('app-buyer-analytics')).toBeNull();
    expect(view.querySelector('.seller-order')).not.toBeNull();
    http.verify();
  });

  it('renders separate seller sections and appends the next page', async () => {
    const harness = await openBuyerOrders();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne({ method: 'GET', url: '/orders?page=0&size=20&status=IN_PROCESS' }).flush({
      content: [sellerA], page: { number: 0, size: 20, totalPages: 2, totalElements: 21 },
    });
    harness.detectChanges();

    harness.routeNativeElement!.querySelector<HTMLButtonElement>('.order-list-state button')!.click();
    http.expectOne({ method: 'GET', url: '/orders?page=1&size=20&status=IN_PROCESS' }).flush({
      content: [sellerB], page: { number: 1, size: 20, totalPages: 2, totalElements: 21 },
    });
    harness.detectChanges();

    const [first, second] = harness.routeNativeElement!.querySelectorAll('.seller-order');
    expect(first.getAttribute('aria-labelledby')).toBe('order-order-a');
    expect(second.getAttribute('aria-labelledby')).toBe('order-order-b');
    expect(first.textContent).toContain('Keyboard');
    expect(first.textContent).toContain('Mouse');
    expect(first.textContent).toContain('1 unit');
    expect(first.textContent).toContain('2 units');
    expect(first.textContent).toContain('Order total');
    expect(first.textContent).not.toContain('Cable');
    expect(second.textContent).toContain('Cable');
    expect(harness.routeNativeElement!.querySelector('.order-list-state button')).toBeNull();
    http.verify();
  });

  it('opens details from the order card without changing the history route', async () => {
    const harness = await openBuyerOrders();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne('/orders?page=0&size=20&status=IN_PROCESS').flush({
      content: [sellerA], page: { number: 0, size: 20, totalPages: 1, totalElements: 1 },
    });
    harness.detectChanges();

    harness.routeNativeElement!.querySelector<HTMLButtonElement>('.seller-order .order-card-trigger')!.click();
    harness.detectChanges();
    http.expectOne({ method: 'GET', url: '/orders/order-a' }).flush({
      ...sellerA,
      deliveryAddress: '34 Saved Street',
      timeline: [
        { status: 'IN_PROCESS', changedAt: '2026-01-01T10:00:00Z' },
        { status: 'SHIPPED', changedAt: '2026-01-02T10:00:00Z' },
      ],
      status: 'SHIPPED',
    });
    harness.detectChanges();
    await harness.fixture.whenStable();

    const dialog = TestBed.inject(OverlayContainer).getContainerElement();
    expect(dialog.textContent).toContain('34 Saved Street');
    const mouseLine = dialog.querySelectorAll('.order-items li')[1];
    expect(mouseLine.querySelector('strong')?.textContent).toBe('Mouse');
    expect(mouseLine.querySelector('.secondary')?.textContent?.replace(/\s+/g, ' ').trim())
      .toMatch(/^2 × MAD ?10\.00$/);
    expect(mouseLine.textContent).toContain('20.00');
    expect(dialog.querySelector('.order-total')?.textContent).toContain('70.00');
    const events = dialog.querySelectorAll('.timeline li');
    expect(events[0].textContent).toContain('Order placed');
    expect(events[1].textContent).toContain('Shipped');
    expect(events[1].querySelector('time')?.getAttribute('datetime')).toBe('2026-01-02T10:00:00Z');
    expect(TestBed.inject(Router).url).toBe('/shop/orders');
    http.verify();
  });

  it('resets paging on filter changes and keeps the status and dates for the next page', async () => {
    const harness = await openBuyerOrders();
    const http = TestBed.inject(HttpTestingController);
    const view = harness.routeNativeElement!;
    const page = { number: 0, size: 20, totalPages: 2, totalElements: 21 };
    http.expectOne('/orders?page=0&size=20&status=IN_PROCESS').flush({ content: [sellerA], page });
    harness.detectChanges();

    view.querySelectorAll<HTMLButtonElement>('[mat-tab-link]')[2].click();
    http.expectOne('/orders?page=0&size=20&status=DELIVERED').flush({
      content: [{ ...sellerB, status: 'DELIVERED' }],
      page,
    });
    harness.detectChanges();
    expect(view.querySelector('[aria-labelledby="order-order-a"]')).toBeNull();

    const start = view.querySelector<HTMLInputElement>('input[formControlName="from"]')!;
    const end = view.querySelector<HTMLInputElement>('input[formControlName="to"]')!;
    start.value = '2026-12-20';
    start.dispatchEvent(new Event('input'));
    end.value = '2026-12-21';
    end.dispatchEvent(new Event('input'));
    view.querySelector<HTMLButtonElement>('button[type="submit"]')!.click();

    for (const number of [0, 1]) {
      const request = http.expectOne((req) => req.url === '/orders' && req.params.get('page') === String(number));
      expect(request.request.params.get('status')).toBe('DELIVERED');
      expect(request.request.params.get('createdFrom')).toBe(new Date(2026, 11, 20).toISOString());
      expect(request.request.params.get('createdBefore')).toBe(new Date(2026, 11, 22).toISOString());
      request.flush({
        content: [{ ...(number === 0 ? sellerA : sellerB), status: 'DELIVERED' }],
        page: { ...page, number },
      });
      harness.detectChanges();
      if (number === 0) {
        view.querySelector<HTMLButtonElement>('.order-list-state button')!.click();
      }
    }
    expect(view.querySelectorAll('.seller-order')).toHaveSize(2);
    http.verify();
  });

  it('lets the seller ship an order and updates the available actions', async () => {
    const harness = await openSellerOrders();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne('/orders?page=0&size=20&status=IN_PROCESS').flush({
      content: [sellerA], page: { number: 0, size: 20, totalPages: 1, totalElements: 1 },
    });
    harness.detectChanges();

    const view = harness.routeNativeElement!;
    expect(view.querySelector('app-buyer-analytics')).toBeNull();
    expect(view.querySelector('app-seller-analytics')?.textContent).toContain('No delivered sales yet.');
    view.querySelector<HTMLButtonElement>('.order-actions button')!.click();
    http.expectNone('/orders/order-a');
    const change = http.expectOne({ method: 'PATCH', url: '/orders/status' });
    expect(change.request.body).toEqual({ orderId: 'order-a', status: 'SHIPPED' });
    change.flush({ ...sellerA, status: 'SHIPPED' });
    const page = { number: 0, size: 20, totalPages: 1, totalElements: 1 };
    http.expectOne('/orders?page=0&size=20&status=SHIPPED').flush({
      content: [{ ...sellerA, status: 'SHIPPED' }], page,
    });
    harness.detectChanges();
    expect(view.querySelector('.order-status')?.textContent).toContain('Shipped');
    expect(view.querySelector('.order-actions')?.textContent).toContain('Mark as delivered');
    expect(view.querySelector('.order-actions')?.textContent).not.toContain('Cancel order');
    http.verify();
  });

  for (const route of ['/shop/orders', '/seller/orders']) {
    it(`shows an error and removes an already-cancelled order from In Process for ${route}`, async () => {
      const harness = route === '/shop/orders'
        ? await openBuyerOrders()
        : await openSellerOrders();
      const http = TestBed.inject(HttpTestingController);
      const page = { number: 0, size: 20, totalPages: 1, totalElements: 1 };
      http.expectOne('/orders?page=0&size=20&status=IN_PROCESS').flush({ content: [sellerA], page });
      harness.detectChanges();

      const view = harness.routeNativeElement!;
      const cancel = Array.from(view.querySelectorAll<HTMLButtonElement>('.order-actions button'))
        .find((button) => button.textContent?.includes('Cancel order'))!;
      cancel.click();
      const request = http.expectOne({ method: 'PATCH', url: '/orders/status' });
      expect(request.request.body).toEqual({ orderId: 'order-a', status: 'CANCELLED' });
      request.flush(
        { message: 'This order has already been cancelled.', details: { orderStatus: 'CANCELLED' } },
        { status: 409, statusText: 'Conflict' },
      );
      harness.detectChanges();

      expect(view.querySelector('[aria-labelledby="order-order-a"]')).toBeNull();
      expect(view.querySelector('.cancellation-error')?.textContent)
        .toContain('This order has already been cancelled.');

      http.expectOne('/orders?page=0&size=20&status=IN_PROCESS').flush({ content: [sellerB], page });
      harness.detectChanges();

      expect(view.querySelector('[aria-labelledby="order-order-a"]')).toBeNull();
      expect(view.querySelector('[aria-labelledby="order-order-b"]')).not.toBeNull();
      expect(view.querySelector('.cancellation-error')?.textContent)
        .toContain('This order has already been cancelled.');
      http.verify();
    });
  }

  it('lets the buyer remove a delivered order and reloads the same tab', async () => {
    const harness = await openBuyerOrders();
    const http = TestBed.inject(HttpTestingController);
    const page = { number: 0, size: 20, totalPages: 1, totalElements: 1 };
    http.expectOne('/orders?page=0&size=20&status=IN_PROCESS').flush({ content: [sellerA], page });
    harness.detectChanges();

    const view = harness.routeNativeElement!;
    expect(view.querySelector('.order-remove')).toBeNull();
    view.querySelectorAll<HTMLButtonElement>('[mat-tab-link]')[2].click();
    const deliveredUrl = '/orders?page=0&size=20&status=DELIVERED';
    http.expectOne(deliveredUrl).flush({ content: [{ ...sellerA, status: 'DELIVERED' }], page });
    harness.detectChanges();

    view.querySelector<HTMLButtonElement>('.order-remove')!.click();
    const removal = http.expectOne({ method: 'DELETE', url: '/orders/order-a' });
    expect(removal.request.body).toBeNull();
    removal.flush(null, { status: 204, statusText: 'No Content' });
    http.expectOne(deliveredUrl).flush({ content: [], page });
    harness.detectChanges();

    expect(view.querySelector('.seller-order')).toBeNull();
    expect(view.textContent).toContain('No orders match these filters.');
    http.verify();
  });

  it('shows redo item issues and opens the cart after a successful retry', async () => {
    const harness = await openBuyerOrders();
    const http = TestBed.inject(HttpTestingController);
    const page = { number: 0, size: 20, totalPages: 1, totalElements: 1 };
    http.expectOne('/orders?page=0&size=20&status=IN_PROCESS').flush({ content: [sellerA], page });
    harness.detectChanges();

    const view = harness.routeNativeElement!;
    expect(view.querySelector('.order-redo')).toBeNull();
    view.querySelectorAll<HTMLButtonElement>('[mat-tab-link]')[2].click();
    http.expectOne('/orders?page=0&size=20&status=DELIVERED').flush({
      content: [{ ...sellerA, status: 'DELIVERED' }], page,
    });
    harness.detectChanges();

    const redo = view.querySelector<HTMLButtonElement>('.order-redo')!;
    const navigate = spyOn(TestBed.inject(Router), 'navigate').and.resolveTo(true);
    redo.click();
    harness.detectChanges();
    expect(redo.disabled).toBeTrue();
    const orderPage = harness.routeDebugElement!.componentInstance as OrderPage;
    orderPage.redoOrder('order-a');
    http.expectOne({ method: 'POST', url: '/orders/order-a/redo' }).flush({
      message: 'Some items could not be added. Your cart is unchanged.',
      details: { items: [{ productId: 'mouse', productName: 'Mouse', message: 'This product is out of stock.' }] },
    }, { status: 409, statusText: 'Conflict' });
    harness.detectChanges();

    expect(view.querySelector('.order-action-error')?.textContent).toContain('Mouse. This product is out of stock.');
    expect(navigate).not.toHaveBeenCalled();

    redo.click();
    http.expectOne({ method: 'POST', url: '/orders/order-a/redo' })
      .flush(null, { status: 204, statusText: 'No Content' });
    expect(navigate).toHaveBeenCalledOnceWith(['/shop/cart']);
    http.verify();
  });

  it('shows checkout feedback while loading history without the checkout reference', async () => {
    const harness = await RouterTestingHarness.create();
    await TestBed.inject(Router).navigateByUrl('/shop/orders', {
      info: { orderPlaced: true, cartCleanupFailed: true },
    });
    harness.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne('/orders/analytics').flush(emptyAnalytics);
    http.expectOne({ method: 'GET', url: '/orders?page=0&size=20&status=IN_PROCESS' }).flush({
      content: [sellerA], page: { number: 0, size: 20, totalPages: 1, totalElements: 1 },
    });
    harness.detectChanges();

    expect(harness.routeNativeElement!.textContent).toContain('Order placed successfully.');
    expect(harness.routeNativeElement!.textContent).toContain('Some purchased items may still be in your cart.');
    http.verify();
  });
});
