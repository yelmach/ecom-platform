export interface CreateOrderRequest {
  checkoutId: string;
  items: { productId: string; quantity: number; reviewedUnitPrice: number }[];
  deliveryAddress: string;
  paymentMethod: 'PAY_ON_DELIVERY';
}

export interface OrderItem {
  productId: string;
  productName: string;
  quantity: number;
  unitPrice: number;
  quantityTotalPrice: number;
}

export interface SellerOrder {
  orderId: string;
  status: 'PENDING' | 'CONFIRMED' | 'SHIPPED' | 'DELIVERED' | 'CANCELLED';
  items: OrderItem[];
  totalAmount: number;
}

export interface CreateOrderResponse {
  items: OrderItem[];
  totalAmount: number;
  deliveryAddress: string;
  paymentMethod: 'PAY_ON_DELIVERY';
  orders: SellerOrder[];
  cartCleanupFailed: boolean;
}

export interface CheckoutConflictDetails {
  items: { productId: string; message: string; currentUnitPrice: number | null }[];
}
