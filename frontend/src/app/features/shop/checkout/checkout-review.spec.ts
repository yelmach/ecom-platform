import { Location } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { of } from 'rxjs';

import { CartItem, CartResponse } from '../../../core/models/cart';
import { CartService } from '../../../core/services/cart.service';
import { CheckoutReview } from './checkout-review';

describe('Checkout review', () => {
  const keyboard: CartItem = {
    productId: 'keyboard', productName: 'Keyboard', quantity: 2, availableQuantity: 5,
    unitPrice: 12.55, quantityTotalPrice: 25.10, availability: 'AVAILABLE', mediaIds: [],
  };
  const mouse: CartItem = {
    productId: 'mouse', productName: 'Mouse', quantity: 1, availableQuantity: 4,
    unitPrice: 1.23, quantityTotalPrice: 1.23, availability: 'AVAILABLE', mediaIds: [],
  };
  const missing: CartItem = {
    productId: 'missing', productName: null, quantity: 1, availableQuantity: 0,
    unitPrice: null, quantityTotalPrice: null, availability: 'DELETED',
  };
  const fullCart: CartResponse = { items: [keyboard, mouse, missing], total: 26.33 };
  let api: jasmine.SpyObj<CartService>;

  beforeEach(() => {
    api = jasmine.createSpyObj<CartService>('CartService', ['getCart']);
    api.getCart.and.returnValue(of(fullCart));
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        { provide: CartService, useValue: api },
      ],
    });
  });

  it('reviews only the chosen items that remain available in the current cart', () => {
    setHistorySelection(['mouse', 'missing', 'other-buyer-product']);
    api.getCart.and.returnValue(of({ ...fullCart, items: [keyboard, { ...mouse, mediaIds: ['front'] }, missing] }));
    const fixture = TestBed.createComponent(CheckoutReview);
    fixture.detectChanges();

    expect(fixture.componentInstance.items().map((line) => line.productId)).toEqual(['mouse']);
    expect(fixture.componentInstance.total()).toBe(1.23);
    expect(fixture.nativeElement.textContent).toContain('Some selected items are no longer available.');
    const view: HTMLElement = fixture.nativeElement;
    expect(view.querySelector('.review-line .item-info strong')?.textContent?.trim()).toBe('Mouse');
    expect(view.querySelector('.review-line img')).toBeNull();
    TestBed.inject(HttpTestingController).expectNone('/media/images/mouse');
    expect(view.querySelector('.review-line .secondary')?.textContent?.trim()).toContain('1 ×');
    expect(view.querySelector('.cart-toolbar a')?.getAttribute('href')).toBe('/shop/cart');
  });

  it('submits only the selected items and confirms receipt after the API responds', () => {
    setHistorySelection(['mouse']);
    const fixture = TestBed.createComponent(CheckoutReview);
    fixture.detectChanges();
    const view: HTMLElement = fixture.nativeElement;
    const address = view.querySelector('textarea')!;
    const payment = view.querySelector<HTMLInputElement>('input[type="checkbox"]')!;
    const confirm = view.querySelector<HTMLButtonElement>('button[type="submit"]')!;

    address.value = '  12 Example Street\nApartment 4  ';
    address.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    expect(confirm.disabled).toBeTrue();

    payment.click();
    address.value = '   12 Main St   ';
    address.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    expect(confirm.disabled).toBeTrue();

    address.value = '  12 Example Street\nApartment 4  ';
    address.dispatchEvent(new Event('input'));
    fixture.detectChanges();
    expect(confirm.disabled).toBeFalse();
    confirm.click();
    fixture.detectChanges();
    expect(confirm.disabled).toBeTrue();

    const http = TestBed.inject(HttpTestingController);
    const request = http.expectOne({ method: 'POST', url: '/orders' });
    expect(request.request.body).toEqual({
      checkoutId: jasmine.stringMatching(/^[\da-f-]{36}$/),
      items: [{ productId: 'mouse', quantity: 1, reviewedUnitPrice: 1.23 }],
      deliveryAddress: '12 Example Street\nApartment 4',
      paymentMethod: 'PAY_ON_DELIVERY',
    });
    expect(TestBed.inject(Location).getState()).toEqual(jasmine.objectContaining({
      selectedProductIds: ['mouse'], checkoutId: request.request.body.checkoutId,
    }));
    request.error(new ProgressEvent('error'));
    fixture.detectChanges();
    expect(confirm.disabled).toBeFalse();
    confirm.click();
    const retry = http.expectOne({ method: 'POST', url: '/orders' });
    expect(retry.request.body).toEqual(request.request.body);
    retry.flush({
      items: [{ productId: 'mouse', productName: 'Mouse', quantity: 1, unitPrice: 1.23, quantityTotalPrice: 1.23 }],
      totalAmount: 1.23,
      deliveryAddress: '12 Example Street\nApartment 4',
      paymentMethod: 'PAY_ON_DELIVERY',
    });
    fixture.detectChanges();
    expect(view.querySelector('output')?.textContent).toContain('Order request received successfully.');
    http.verify();
  });

  it('shows each conflict on its product row and requires returning to the cart', () => {
    setHistorySelection(['mouse', 'keyboard']);
    const fixture = TestBed.createComponent(CheckoutReview);
    fixture.detectChanges();
    fixture.componentInstance.checkoutForm.setValue({ deliveryAddress: '12 Example Street', payOnDelivery: true });
    fixture.detectChanges();

    const view: HTMLElement = fixture.nativeElement;
    const confirm = view.querySelector<HTMLButtonElement>('button[type="submit"]')!;
    confirm.click();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne({ method: 'POST', url: '/orders' }).flush({
      message: 'Review your cart and confirm again.',
      details: {
        items: [
          { productId: 'mouse', message: 'This product is out of stock.', currentUnitPrice: null },
          { productId: 'mouse', message: 'The unit price changed.', currentUnitPrice: 2.50 },
          { productId: 'keyboard', message: 'This item was removed from your cart.', currentUnitPrice: null },
        ],
      },
    }, { status: 409, statusText: 'Conflict' });
    fixture.detectChanges();

    const [keyboardRow, mouseRow] = view.querySelectorAll('.review-line');
    expect(keyboardRow.textContent).toContain('This item was removed from your cart.');
    expect(keyboardRow.querySelectorAll('.unavailable').length).toBe(1);
    expect(mouseRow.textContent).toContain('This product is out of stock.');
    expect(mouseRow.textContent).toContain('The unit price changed.');
    expect(mouseRow.textContent?.replace(/\s/g, '')).toContain('MAD2.50');
    expect(mouseRow.querySelectorAll('.unavailable').length).toBe(2);

    const alert = view.querySelector('[role="alert"]')!;
    expect(alert.textContent).toContain('Review your cart and confirm again.');
    expect(alert.querySelector('a')?.getAttribute('href')).toBe('/shop/cart');
    expect(confirm.disabled).toBeTrue();
    fixture.componentInstance.confirmOrder();
    http.expectNone('/orders');
    http.verify();
  });

  function setHistorySelection(selectedProductIds: string[]): void {
    TestBed.inject(Location).replaceState('/shop/checkout', '', { selectedProductIds });
  }
});
