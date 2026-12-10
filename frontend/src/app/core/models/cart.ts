export interface CartItemResponse {
  productId: string;
  name: string;
  quantity: number;
  unitPrice: number | null;
  subtotal: number | null;
  availableQuantity: number;
  availability: 'AVAILABLE' | 'DELETED' | 'OUT_OF_STOCK' | 'INSUFFICIENT_STOCK';
  mediaIds?: string[] | null;
}

export interface Cart {
  items: CartItemResponse[];
  totalAmount: number;
}
