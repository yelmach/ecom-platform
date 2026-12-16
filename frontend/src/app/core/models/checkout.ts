import { CartItem } from './cart';

export interface CheckoutRequest {
  checkoutId: string;
  deliveryAddress: string;
  paymentMethod: 'PAY_ON_DELIVERY';
  totalAmount: number;
  items: { productId: string; quantity: number; unitPrice: number }[];
}

export interface CheckoutLineIssue {
  productId: string;
  productName: string | null;
  message: string;
}

export interface CheckoutReviewResponse {
  checkoutId: string;
  status: 'SAVED' | 'PRICE_CHANGED' | 'CART_CHANGED';
  message: string;
  items: CartItem[];
  total: number | null;
  currency: 'MAD';
  issues: CheckoutLineIssue[];
  orderIds: string[];
}
