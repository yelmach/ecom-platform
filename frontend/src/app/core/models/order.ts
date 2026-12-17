export interface CreateOrderRequest {
  checkoutId: string;
  items: { productId: string; quantity: number; reviewedUnitPrice: number }[];
  deliveryAddress: string;
  paymentMethod: 'PAY_ON_DELIVERY';
}

export interface CreateOrderResponse {
  items: {
    productId: string;
    productName: string;
    quantity: number;
    unitPrice: number;
    quantityTotalPrice: number;
  }[];
  totalAmount: number;
  deliveryAddress: string;
  paymentMethod: 'PAY_ON_DELIVERY';
}

export interface CheckoutConflictDetails {
  items: { productId: string; message: string; currentUnitPrice: number | null }[];
}
