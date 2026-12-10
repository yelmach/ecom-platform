import { Location } from '@angular/common';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { Cart, CartItemResponse } from '../../../core/models/cart';
import { CartService } from '../../../core/services/cart.service';
import { CartPage } from './cart-page';

describe('CartPage', () => {
  const keyboard: CartItemResponse = {
    productId: 'keyboard', name: 'Keyboard', quantity: 2, unitPrice: 19.99, subtotal: 39.98,
    availableQuantity: 8, availability: 'AVAILABLE', mediaIds: [],
  };
  const mouse: CartItemResponse = {
    productId: 'mouse', name: 'Mouse', quantity: 1, unitPrice: 10, subtotal: 10,
    availableQuantity: 4, availability: 'AVAILABLE', mediaIds: [],
  };
  const unavailable: CartItemResponse = {
    ...mouse, productId: 'monitor', name: 'Monitor', availableQuantity: 0, availability: 'OUT_OF_STOCK',
  };
  const cart: Cart = { items: [keyboard, mouse, unavailable], totalAmount: 49.98 };
  let service: jasmine.SpyObj<CartService>;
  let routeData: { review?: boolean };
  let historyState: { productIds?: string[] };

  beforeEach(() => {
    service = jasmine.createSpyObj<CartService>('CartService', ['getCart', 'setQuantity', 'removeItem', 'clearCart']);
    service.getCart.and.returnValue(of(cart));
    routeData = {};
    historyState = {};

    TestBed.configureTestingModule({
      imports: [CartPage],
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: CartService, useValue: service },
        { provide: ActivatedRoute, useValue: { snapshot: { data: routeData } } },
        { provide: Location, useValue: { getState: () => historyState } },
      ],
    });
  });

  function openCart(): ComponentFixture<CartPage> {
    const fixture = TestBed.createComponent(CartPage);
    fixture.detectChanges();
    return fixture;
  }

  it('loads saved quantities and selects only available items by default', () => {
    const fixture = openCart();
    const component = fixture.componentInstance;

    expect(service.getCart).toHaveBeenCalledTimes(1);
    expect(fixture.nativeElement.querySelector('output[aria-label="Quantity for Keyboard"]').textContent.trim()).toBe('2');
    expect(fixture.nativeElement.textContent).toContain('Out of stock');
    expect(component.selectedTotal()).toBe(49.98);

    component.toggleSelection('keyboard', false);
    expect(component.checkoutState()).toEqual({ productIds: ['mouse'] });
    expect(component.selectedTotal()).toBe(10);
  });

  it('uses the stepper to increase and decrease the saved quantity', () => {
    service.setQuantity.and.returnValues(
      of({ ...cart, items: [{ ...keyboard, quantity: 3 }, mouse, unavailable] }),
      of(cart),
    );
    const fixture = openCart();

    fixture.nativeElement.querySelector('button[aria-label="Increase quantity for Keyboard"]').click();
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('output[aria-label="Quantity for Keyboard"]').textContent.trim()).toBe('3');

    fixture.nativeElement.querySelector('button[aria-label="Decrease quantity for Keyboard"]').click();
    fixture.detectChanges();
    expect(service.setQuantity.calls.allArgs()).toEqual([['keyboard', 3], ['keyboard', 2]]);
  });

  it('offers removal at one and disables increases when stock is unavailable', () => {
    service.removeItem.and.returnValue(of(undefined));
    const fixture = openCart();

    expect(fixture.nativeElement.querySelector('button[aria-label="Increase quantity for Monitor"]').disabled).toBeTrue();
    expect(fixture.nativeElement.querySelector('button[aria-label="Decrease quantity for Mouse"]')).toBeNull();
    fixture.nativeElement.querySelector('.quantity-stepper button[aria-label="Remove Mouse"]').click();

    expect(service.removeItem).toHaveBeenCalledOnceWith('mouse');
  });

  it('loads the cart again when starting a new page session', () => {
    openCart().destroy();
    const fixture = openCart();

    expect(service.getCart).toHaveBeenCalledTimes(2);
    expect(fixture.componentInstance.cart()?.items[0].quantity).toBe(2);
  });

  it('shows the primary product image in the cart and falls back if it cannot load', async () => {
    const imageUrl = 'data:image/gif;base64,R0lGODlhAQABAIAAAAAAAP///yH5BAEAAAAALAAAAAABAAEAAAIBRAA7';
    service.getCart.and.returnValue(of({
      ...cart,
      items: [{ ...keyboard, mediaIds: ['primary', 'secondary'] }, mouse],
    }));
    const fixture = openCart();
    await fixture.whenStable();
    const http = TestBed.inject(HttpTestingController);
    http.expectOne('/media/images/keyboard').flush({
      images: [{ id: 'secondary', url: '/secondary.jpg' }, { id: 'primary', url: imageUrl }],
    });
    fixture.detectChanges();

    const element: HTMLElement = fixture.nativeElement;
    const photo = element.querySelector<HTMLImageElement>('app-cart-item-image img');
    expect(photo?.getAttribute('src')).toBe(imageUrl);
    const thumbnailTitles = () => Array.from(
      element.querySelectorAll('app-cart-item-image .image-placeholder'),
      (placeholder) => placeholder.textContent?.trim(),
    );
    expect(thumbnailTitles()).toEqual(['Mouse']);
    photo?.dispatchEvent(new Event('error'));
    fixture.detectChanges();

    expect(fixture.nativeElement.querySelector('app-cart-item-image img')).toBeNull();
    expect(thumbnailTitles()).toEqual(['Keyboard', 'Mouse']);
    http.verify();
  });

  it('reviews only the selected lines at current cart prices', () => {
    routeData.review = true;
    historyState.productIds = ['mouse'];
    const fixture = openCart();

    expect(fixture.nativeElement.textContent).toContain('Mouse');
    expect(fixture.nativeElement.textContent).not.toContain('Keyboard');
    expect(fixture.componentInstance.selectedTotal()).toBe(10);
  });

  it('asks buyers to revisit the cart if a selected item is unavailable', () => {
    routeData.review = true;
    historyState.productIds = ['monitor'];
    const fixture = openCart();

    expect(fixture.nativeElement.textContent).toContain('Return to your cart');
  });

  it('shows an empty cart after clearing it', () => {
    service.clearCart.and.returnValue(of(undefined));
    const fixture = openCart();

    fixture.componentInstance.clear();
    fixture.detectChanges();

    expect(service.clearCart).toHaveBeenCalled();
    expect(fixture.nativeElement.textContent).toContain('Your cart is empty');
  });
});
