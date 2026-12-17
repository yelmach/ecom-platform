import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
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
  let params: ReturnType<typeof convertToParamMap>;

  beforeEach(() => {
    api = jasmine.createSpyObj<CartService>('CartService', ['getCart']);
    api.getCart.and.returnValue(of(fullCart));
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        { provide: CartService, useValue: api },
        {
          provide: ActivatedRoute,
          useFactory: () => ({ snapshot: { queryParamMap: params }, queryParamMap: of(params) }),
        },
      ],
    });
  });

  it('reviews only the chosen items that remain available in the current cart', () => {
    params = convertToParamMap({ item: ['mouse', 'missing', 'other-buyer-product'] });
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
    expect(view.querySelector('.cart-toolbar a')?.getAttribute('href')).toContain('/shop/cart?item=mouse');
  });

  it('submits only the selected items and confirms receipt after the API responds', () => {
    params = convertToParamMap({ item: 'mouse' });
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
    fixture.detectChanges();
    expect(confirm.disabled).toBeFalse();
    confirm.click();
    fixture.detectChanges();
    expect(confirm.disabled).toBeTrue();

    const http = TestBed.inject(HttpTestingController);
    const request = http.expectOne({ method: 'POST', url: '/orders' });
    expect(request.request.body).toEqual({
      items: [{ productId: 'mouse', quantity: 1 }],
      deliveryAddress: '12 Example Street\nApartment 4',
      paymentMethod: 'PAY_ON_DELIVERY',
    });
    request.flush({ message: 'Order request received successfully.' });
    fixture.detectChanges();
    expect(view.querySelector('output')?.textContent).toContain('Order request received successfully.');
    http.verify();
  });
});
