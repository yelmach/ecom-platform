import { Location } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { NavigationEnd, provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { filter, firstValueFrom, of, Subject, throwError } from 'rxjs';

import { CartItem, CartResponse } from '../../../core/models/cart';
import { CartService } from '../../../core/services/cart.service';
import { CheckoutReview } from '../checkout/checkout-review';
import { CartPage } from './cart-page';

describe('Shopping cart', () => {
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
  const emptyCart: CartResponse = { items: [], total: 0 };
  let api: jasmine.SpyObj<CartService>;

  beforeEach(() => {
    api = jasmine.createSpyObj<CartService>('CartService', ['getCart', 'setQuantity', 'clearCart', 'remove']);
    api.getCart.and.returnValue(of(fullCart));
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([
          { path: 'shop/cart', component: CartPage },
          { path: 'shop/checkout', component: CheckoutReview },
        ]),
        { provide: CartService, useValue: api },
      ],
    });
  });

  it('uses the first catalog image and falls back to the product title', () => {
    api.getCart.and.returnValue(of({
      ...fullCart, items: [{ ...keyboard, mediaIds: ['front', 'back'] }, mouse, missing],
    }));
    const fixture = openCart();
    const http = TestBed.inject(HttpTestingController);
    const thumbnailUrl = 'data:image/gif;base64,R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7';
    http.expectOne('/media/images/keyboard').flush({
      productId: 'keyboard',
      images: [{ id: 'back', url: '/back.jpg' }, { id: 'front', url: thumbnailUrl }],
    });
    fixture.detectChanges();

    const view: HTMLElement = fixture.nativeElement;
    const thumbnails = view.querySelectorAll('.item-image');
    const image = thumbnails[0].querySelector('img')!;
    expect(image.getAttribute('src')).toBe(thumbnailUrl);
    expect(thumbnails[1].textContent?.trim()).toBe('Mouse');
    expect(thumbnails[2].textContent?.trim()).toBe('Deleted product');

    api.setQuantity.and.returnValue(of(undefined));
    api.getCart.and.returnValue(of({
      ...fullCart, total: 38.88,
      items: [{ ...keyboard, quantity: 3, quantityTotalPrice: 37.65, mediaIds: ['front', 'back'] }, mouse, missing],
    }));
    view.querySelector<HTMLButtonElement>('[aria-label="Increase quantity for Keyboard"]')!.click();
    fixture.detectChanges();
    expect(view.querySelector('.quantity-value')?.textContent?.trim()).toBe('3');
    expect(thumbnails[0].querySelector('img')).toBe(image);
    http.expectNone('/media/images/keyboard');

    image.dispatchEvent(new Event('error'));
    fixture.detectChanges();
    expect(thumbnails[0].textContent?.trim()).toBe('Keyboard');
    http.verify();
  });

  it('updates the selected total and preserves the selection in history with clean URLs', async () => {
    const router = TestBed.inject(Router);
    const location = TestBed.inject(Location);
    router.setUpLocationChangeListener();
    const harness = await RouterTestingHarness.create();
    const page = await harness.navigateByUrl('/shop/cart', CartPage);
    expect(page.selectedIds()).toEqual(['keyboard', 'mouse']);
    expect(page.total()).toBe(26.33);
    const view = harness.routeNativeElement!;
    expect(view.textContent).toContain('removed from the catalog');
    expect(view.querySelector('.line-total')?.textContent?.replace(/\s/g, '')).toBe('MAD25.10');
    const selection = view.querySelector<HTMLInputElement>('input[type=checkbox]');
    selection!.click();
    harness.detectChanges();

    expect(page.selectedIds()).toEqual(['mouse']);
    expect(page.total()).toBe(1.23);
    const checkoutLink = view.querySelector<HTMLAnchorElement>('a[href="/shop/checkout"]')!;
    await navigate(() => checkoutLink.click());
    expect(location.path()).toBe('/shop/checkout');
    expect(location.getState()).toEqual(jasmine.objectContaining({ selectedProductIds: ['mouse'] }));
    expect(harness.routeNativeElement?.querySelector('.review-line strong')?.textContent).toBe('Mouse');

    await navigate(() => location.back());
    expect(location.path()).toBe('/shop/cart');
    expect((harness.routeDebugElement?.componentInstance as CartPage).selectedIds()).toEqual(['mouse']);

    await navigate(() => location.forward());
    expect(location.path()).toBe('/shop/checkout');
    expect((harness.routeDebugElement?.componentInstance as CheckoutReview).items().map((item) => item.productId))
      .toEqual(['mouse']);

    const cartLink = harness.routeNativeElement!.querySelector<HTMLAnchorElement>('a[href="/shop/cart"]')!;
    await navigate(() => cartLink.click());
    expect(location.path()).toBe('/shop/cart');
    expect((harness.routeDebugElement?.componentInstance as CartPage).selectedIds()).toEqual(['mouse']);

    async function navigate(action: () => void): Promise<void> {
      const navigation = firstValueFrom(router.events.pipe(filter((event) => event instanceof NavigationEnd)));
      action();
      await navigation;
      harness.detectChanges();
    }
  });

  it('saves a stepper change and reads the persisted quantity when a new page opens', () => {
    const fixture = openCart();
    const view: HTMLElement = fixture.nativeElement;
    const increase = view.querySelector<HTMLButtonElement>('[aria-label="Increase quantity for Keyboard"]')!;
    const quantity = view.querySelector('.quantity-value')!;
    expect(quantity.textContent?.trim()).toBe('2');

    api.setQuantity.and.returnValue(of(undefined));
    api.getCart.and.returnValue(of({
      ...fullCart, total: 37.65, items: [{ ...keyboard, quantity: 3, quantityTotalPrice: 37.65 }],
    }));
    increase.click();
    fixture.detectChanges();

    expect(api.setQuantity).toHaveBeenCalledOnceWith('keyboard', 3);
    expect(quantity.textContent?.trim()).toBe('3');
    expect(fixture.componentInstance.total()).toBe(37.65);
    expect(openCart().componentInstance.cart()?.items[0].quantity).toBe(3);
  });

  it('keeps the summary and selection controls steady while a quantity change is saved', () => {
    const save = new Subject<void>();
    const refreshedCart = new Subject<CartResponse>();
    const fixture = openCart();
    const view: HTMLElement = fixture.nativeElement;
    const clear = view.querySelector<HTMLButtonElement>('.clear-cart')!;
    const checkout = view.querySelector<HTMLAnchorElement>('.checkout-action')!;
    const summary = view.querySelector('.cart-summary')!;
    const mouseCheckbox = view.querySelector<HTMLInputElement>('[aria-label="Select Mouse for checkout"]')!;
    const clearColor = getComputedStyle(clear).color;
    const checkoutBackground = getComputedStyle(checkout).backgroundColor;

    api.setQuantity.and.returnValue(save);
    api.getCart.and.returnValue(refreshedCart);
    view.querySelector<HTMLButtonElement>('[aria-label="Increase quantity for Keyboard"]')!.click();
    fixture.detectChanges();

    expect(clear.disabled).toBeTrue();
    expect(checkout.getAttribute('aria-disabled')).toBe('true');
    expect(getComputedStyle(clear).color).toBe(clearColor);
    expect(getComputedStyle(checkout).backgroundColor).toBe(checkoutBackground);
    expect(mouseCheckbox.disabled).toBeFalse();
    mouseCheckbox.click();
    fixture.detectChanges();

    save.next(undefined);
    save.complete();
    fixture.detectChanges();
    expect(view.querySelector('.cart-summary')).toBe(summary);
    expect(clear.disabled).toBeTrue();
    expect(mouseCheckbox.disabled).toBeFalse();

    refreshedCart.next({
      ...fullCart, total: 38.88,
      items: [{ ...keyboard, quantity: 3, quantityTotalPrice: 37.65 }, mouse, missing],
    });
    refreshedCart.complete();
    fixture.detectChanges();

    expect(clear.disabled).toBeFalse();
    expect(mouseCheckbox.checked).toBeFalse();
    expect(fixture.componentInstance.total()).toBe(37.65);
  });

  it('caps increases at available stock and lets a buyer lower an over-stock quantity', () => {
    api.getCart.and.returnValue(of({
      ...fullCart, items: [{ ...keyboard, quantity: 5, availableQuantity: 2, availability: 'INSUFFICIENT_STOCK' }],
    }));
    const fixture = openCart();
    const view: HTMLElement = fixture.nativeElement;
    const increase = view.querySelector<HTMLButtonElement>('[aria-label="Increase quantity for Keyboard"]')!;
    const decrease = view.querySelector<HTMLButtonElement>('[aria-label="Decrease quantity for Keyboard"]')!;
    expect(increase.disabled).toBeTrue();
    increase.click();
    expect(api.setQuantity).not.toHaveBeenCalled();

    api.setQuantity.and.returnValue(of(undefined));
    api.getCart.and.returnValue(of({ ...fullCart, items: [{ ...keyboard, availableQuantity: 2 }] }));
    decrease.click();
    fixture.detectChanges();

    expect(api.setQuantity).toHaveBeenCalledOnceWith('keyboard', 2);
    expect(view.querySelector('.quantity-value')?.textContent?.trim()).toBe('2');
    expect(increase.disabled).toBeTrue();
  });

  it('removes unavailable items and shows the empty state after clearing', () => {
    const fixture = openCart();
    const view: HTMLElement = fixture.nativeElement;
    api.remove.and.returnValue(of(undefined));
    api.getCart.and.returnValue(of({ ...fullCart, items: [keyboard, mouse] }));
    view.querySelector<HTMLButtonElement>('[aria-label="Remove Deleted product"]')!.click();
    expect(api.remove).toHaveBeenCalledOnceWith('missing');
    fixture.detectChanges();

    api.getCart.and.returnValue(of({ ...fullCart, items: [keyboard] }));
    view.querySelector<HTMLButtonElement>('[aria-label="Remove Mouse"]')!.click();
    expect(api.remove).toHaveBeenCalledWith('mouse');
    expect(api.setQuantity).not.toHaveBeenCalled();

    api.clearCart.and.returnValue(of(undefined));
    api.getCart.and.returnValue(of(emptyCart));
    fixture.componentInstance.clear();
    fixture.detectChanges();
    expect(api.clearCart).toHaveBeenCalledTimes(1);
    expect(fixture.nativeElement.textContent).toContain('Your cart is empty.');
  });

  it('lets the buyer retry when loading fails', () => {
    api.getCart.and.returnValue(throwError(() => new Error('Offline')));
    const fixture = openCart();
    expect(fixture.nativeElement.textContent).toContain('We could not load your cart.');
    api.getCart.and.returnValue(of(fullCart));
    fixture.componentInstance.load();
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Keyboard');
  });

  function openCart(): ComponentFixture<CartPage> {
    const fixture = TestBed.createComponent(CartPage);
    fixture.detectChanges();
    return fixture;
  }
});
