import { Location } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideLocationMocks } from '@angular/common/testing';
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
        provideLocationMocks(),
        provideRouter([]),
        { provide: CartService, useValue: api },
      ],
    });
  });

  it('reviews only the chosen items that remain available in the current cart', () => {
    selectForCheckout('mouse', 'missing', 'other-buyer-product');
    api.getCart.and.returnValue(of({ ...fullCart, items: [keyboard, { ...mouse, mediaIds: ['front'] }, missing] }));
    const fixture = TestBed.createComponent(CheckoutReview);
    fixture.detectChanges();

    expect(fixture.componentInstance.items().map((line) => line.productId)).toEqual(['mouse']);
    expect(fixture.componentInstance.total()).toBe(1.23);
    expect(fixture.nativeElement.textContent).toContain('A selected item is no longer in your cart.');
    const view: HTMLElement = fixture.nativeElement;
    expect(view.querySelector('.review-line .item-info strong')?.textContent?.trim()).toBe('Mouse');
    expect(view.querySelector('.review-line img')).toBeNull();
    TestBed.inject(HttpTestingController).expectNone('/media/images/mouse');
    expect(view.querySelector('.review-line .secondary')?.textContent?.trim()).toContain('1 ×');
    expect(view.querySelector('.cart-toolbar a')?.getAttribute('href')).toBe('/shop/cart');
    fixture.componentInstance.updateAddress('42 Market Street');
    fixture.detectChanges();
    expect(view.querySelector<HTMLButtonElement>('.checkout-form button')?.disabled).toBeTrue();
  });

  it('requires an address and reconfirms a changed price with the same checkout ID', () => {
    selectForCheckout('mouse');
    const fixture = TestBed.createComponent(CheckoutReview);
    fixture.detectChanges();
    const http = TestBed.inject(HttpTestingController);
    const view: HTMLElement = fixture.nativeElement;
    const button = view.querySelector<HTMLButtonElement>('.checkout-form button')!;
    const address = view.querySelector<HTMLTextAreaElement>('#delivery-address')!;
    expect(button.disabled).toBeTrue();

    address.value = ' 42 Market Street ';
    address.dispatchEvent(new Event('input', { bubbles: true }));
    fixture.detectChanges();
    expect(button.disabled).toBeTrue();
    view.querySelector<HTMLInputElement>('input[name="payOnDelivery"]')!.click();
    fixture.detectChanges();
    expect(button.disabled).toBeFalse();
    button.click();
    fixture.detectChanges();
    expect(button.disabled).toBeTrue();

    const first = http.expectOne({ method: 'POST', url: '/orders' });
    const checkoutId = first.request.body.checkoutId;
    expect(checkoutId).toEqual(jasmine.any(String));
    expect(first.request.body.deliveryAddress).toBe('42 Market Street');
    expect(first.request.body.paymentMethod).toBe('PAY_ON_DELIVERY');
    expect(first.request.body.totalAmount).toBe(1.23);
    expect(first.request.body.items).toEqual([{ productId: 'mouse', quantity: 1, unitPrice: 1.23 }]);

    const quote = { checkoutId, total: 2.50, currency: 'MAD', issues: [],
      items: [{ ...mouse, unitPrice: 2.50, quantityTotalPrice: 2.50 }] };
    first.flush({ ...quote, status: 'PRICE_CHANGED', message: 'Prices changed. Review the updated total and confirm again.' },
      { status: 409, statusText: 'Conflict' });
    fixture.detectChanges();

    expect(fixture.componentInstance.total()).toBe(2.50);
    expect(view.querySelector('output')?.textContent).toContain('confirm again');
    expect(button.disabled).toBeFalse();
    http.expectNone('/orders');
    button.click();
    const second = http.expectOne({ method: 'POST', url: '/orders' });
    expect(second.request.body.checkoutId).toBe(checkoutId);
    expect(second.request.body.items).toEqual([{ productId: 'mouse', quantity: 1, unitPrice: 2.50 }]);
    second.flush({ ...quote, status: 'SAVED', message: 'Checkout complete.', orderIds: ['order-1'] });
    fixture.detectChanges();
    expect(second.request.body.totalAmount).toBe(2.50);
    expect(view.textContent).toContain('Checkout complete.');
    expect(view.textContent).not.toContain('order-1');
    expect(view.querySelector('.checkout-form')).toBeNull();
    http.verify();
  });

  it('retries the same checkout after a refresh even if its items are gone', () => {
    const checkoutId = '187d46b5-7349-46f1-aeb6-1915fdbcc669';
    const items = [{ productId: 'mouse', quantity: 1, unitPrice: 1.23 }];
    TestBed.inject(Location).replaceState('/shop/checkout', '', {
      selectedProductIds: ['mouse'], checkoutAttempt: { checkoutId, items, totalAmount: 1.23 },
    });
    api.getCart.and.returnValue(of({ ...fullCart, items: [] }));
    const fixture = TestBed.createComponent(CheckoutReview);
    fixture.detectChanges();
    fixture.componentInstance.updateAddress('42 Market Street');
    fixture.componentInstance.payOnDelivery.set(true);

    fixture.componentInstance.confirm(new Event('submit'));
    const http = TestBed.inject(HttpTestingController);
    const request = http.expectOne('/orders');
    expect(request.request.body).toEqual({ checkoutId, items, deliveryAddress: '42 Market Street',
      paymentMethod: 'PAY_ON_DELIVERY', totalAmount: 1.23 });
    request.flush({ checkoutId, status: 'SAVED', orderIds: ['order-1'], total: 1.23, message: 'Checkout complete.' });
    fixture.detectChanges();

    expect(fixture.nativeElement.textContent).toContain('Checkout complete.');
    expect(fixture.componentInstance.canConfirm()).toBeFalse();
    http.verify();
  });

  it('shows removed and out-of-stock items when the cart changes after checkout opens', () => {
    selectForCheckout('keyboard', 'mouse');
    const fixture = TestBed.createComponent(CheckoutReview);
    fixture.detectChanges();
    const view: HTMLElement = fixture.nativeElement;
    const button = view.querySelector<HTMLButtonElement>('.checkout-form button')!;
    fixture.componentInstance.updateAddress('42 Market Street');
    fixture.componentInstance.payOnDelivery.set(true);
    fixture.detectChanges();
    button.click();

    const http = TestBed.inject(HttpTestingController);
    const request = http.expectOne({ method: 'POST', url: '/orders' });
    request.flush({
      checkoutId: request.request.body.checkoutId,
      status: 'CART_CHANGED',
      message: 'Some selected items changed. Review your cart to continue.',
      total: null, currency: 'MAD', items: [],
      issues: [
        { productId: 'keyboard', productName: null, message: 'This item is no longer in your cart.' },
        { productId: 'mouse', productName: 'Mouse', message: 'This product is out of stock.' },
      ],
    }, { status: 409, statusText: 'Conflict' });
    fixture.detectChanges();

    const alert = view.querySelector('.checkout-form [role="alert"]');
    expect(alert?.textContent).toContain('Review your cart to continue.');
    const issues = alert?.querySelectorAll('li');
    expect(issues?.[0]?.textContent).toContain('Keyboard · This item is no longer in your cart.');
    expect(issues?.[1]?.textContent).toContain('Mouse · This product is out of stock.');
    expect(button.disabled).toBeTrue();
    http.verify();
  });

  function selectForCheckout(...selectedProductIds: string[]): void {
    TestBed.inject(Location).replaceState('/shop/checkout', '', { selectedProductIds });
  }
});
