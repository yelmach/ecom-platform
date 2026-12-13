import { Observable } from "rxjs";

export interface CartImageRequest {
    mediaKey: string;
    url: Observable<string | null>;
}

export interface CartItem {
    productId: string;
    productName: string | null;
    mediaIds?: string[] | null;
    quantity: number;
    availableQuantity: number;
    unitPrice: number | null;
    quantityTotalPrice: number | null;
    availability: 'AVAILABLE' | 'DELETED' | 'OUT_OF_STOCK' | 'INSUFFICIENT_STOCK';
}

export interface CartSnapshot {
    items: CartItem[];
    total: number;
    currency: 'MAD';
}