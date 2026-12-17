export interface CreateOrderRequest {
  items: { productId: string; quantity: number }[];
  deliveryAddress: string;
  paymentMethod: 'PAY_ON_DELIVERY';
}

export interface CreateOrderResponse {
  message: string;
}
