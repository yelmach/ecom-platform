export interface CreateOrderRequest {
  checkoutId: string;
  items: { productId: string; quantity: number; reviewedUnitPrice: number }[];
  deliveryAddress: string;
}

export interface OrderItem {
  productId: string;
  productName: string;
  quantity: number;
  unitPrice: number;
  quantityTotalPrice: number;
}

export type OrderStatus = 'IN_PROCESS' | 'SHIPPED' | 'DELIVERED' | 'CANCELLED';

export interface OrderFilters {
  status: OrderStatus;
  createdFrom?: string;
  createdBefore?: string;
}

export interface SellerOrder {
  orderId: string;
  sellerId: string;
  createdAt: string;
  status: OrderStatus;
  cancelling: boolean;
  items: OrderItem[];
  totalAmount: number;
}

export interface CreateOrderResponse {
  items: OrderItem[];
  totalAmount: number;
  deliveryAddress: string;
  orders: SellerOrder[];
  cartCleanupFailed: boolean;
}

export interface RedoOrderIssue {
  productId: string;
  productName: string;
  message: string;
}

export interface CheckoutConflictDetails {
  items: { productId: string; message: string; currentUnitPrice: number | null }[];
}
