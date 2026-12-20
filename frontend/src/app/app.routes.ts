import { Routes } from '@angular/router';
import { authGuard } from './core/guards/auth.guard';
import { sellerGuard } from './core/guards/seller.guard';
import { productOwnerGuard } from './core/guards/product-owner.guard';
import { buyerGuard } from './core/guards/buyer.guard';

export const routes: Routes = [
  {
    path: '',
    redirectTo: '/shop',
    pathMatch: 'full',
  },
  {
    path: 'register',
    loadComponent: () => import('./features/auth/register/register').then((m) => m.Register),
    canActivate: [authGuard],
  },
  {
    path: 'login',
    loadComponent: () => import('./features/auth/login/login').then((m) => m.Login),
    canActivate: [authGuard],
  },
  {
    path: 'shop/cart',
    loadComponent: () => import('./features/shop/cart/cart-page').then((m) => m.CartPage),
    canActivate: [buyerGuard],
  },
  {
    path: 'shop/checkout',
    loadComponent: () => import('./features/shop/checkout/checkout-review').then((m) => m.CheckoutReview),
    canActivate: [buyerGuard],
  },
  {
    path: 'shop/orders',
    loadComponent: () => import('./features/shop/order/orderPage').then((m) => m.OrderPage),
    canActivate: [buyerGuard],
  },
  {
    path: 'shop',
    loadComponent: () =>
      import('./features/shop/product-list/product-list').then((m) => m.ProductList),
  },
  {
    path: 'seller',
    loadComponent: () => import('./features/seller/dashboard/dashboard').then((m) => m.Dashboard),
    canActivate: [sellerGuard],
  },
  {
    path: 'seller/orders',
    loadComponent: () => import('./features/shop/order/orderPage').then((m) => m.OrderPage),
    canActivate: [sellerGuard],
    data: { sellerView: true },
  },
  {
    path: 'seller/create',
    loadComponent: () =>
      import('./features/seller/new-product/new-product').then((m) => m.NewProduct),
    canActivate: [sellerGuard],
  },
  {
    path: 'seller/edit/:id',
    loadComponent: () =>
      import('./features/seller/new-product/new-product').then((m) => m.NewProduct),
    canActivate: [sellerGuard, productOwnerGuard],
  },
];
