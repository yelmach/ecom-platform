import { Component, signal } from '@angular/core';
import { RouterOutlet } from '@angular/router';
import type { ProductList } from './features/shop/product-list/product-list';
import { Header } from './shared/components/header/header';

@Component({
  selector: 'app-root',
  imports: [RouterOutlet, Header],
  templateUrl: './app.html',
  styleUrl: './app.scss',
})
export class App {
  protected readonly title = signal('frontend');
  protected readonly filtersExpanded = signal(false);

  protected onRouteActivate(component: unknown): void {
    if (component && typeof component === 'object' && 'filtersApplied' in component) {
      const { filtersApplied } = component as Pick<ProductList, 'filtersApplied'>;
      filtersApplied.subscribe(() => this.filtersExpanded.set(false));
    }
  }
}
