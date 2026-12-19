import { CurrencyPipe, Location, TitleCasePipe } from '@angular/common';
import { Component, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { MatButton } from '@angular/material/button';
import { RouterLink } from '@angular/router';
import { catchError, map, of, startWith } from 'rxjs';
import { cartErrorMessage } from '../../../core/services/cart.service';
import { OrderService } from '../../../core/services/order.service';

@Component({
  selector: 'app-orderPage',
  imports: [CurrencyPipe, TitleCasePipe, MatButton, RouterLink],
  templateUrl: './orderPage.html',
  styleUrl: '../cart/cart-page.scss',
})
export class OrderPage {
  private readonly orders = inject(OrderService);
  private readonly navigationState = inject(Location).getState() as {
    checkoutId?: string;
    cartCleanupFailed?: boolean;
  } | null;

  readonly cartCleanupFailed = this.navigationState?.cartCleanupFailed === true;
  readonly result = toSignal(this.navigationState?.checkoutId
    ? this.orders.getOrder(this.navigationState.checkoutId).pipe(
        map((checkout) => ({ checkout, error: '' })),
        catchError((error: unknown) => of({
          checkout: null,
          error: cartErrorMessage(error, 'We could not load this checkout confirmation.'),
        })),
        startWith(null),
      )
    : of({ checkout: null, error: 'This confirmation page is missing a checkout reference.' }),
  );
}
