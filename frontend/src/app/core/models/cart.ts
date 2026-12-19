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

export interface CartResponse {
    items: CartItem[];
    total: number;
}

export function readSelectedProductIds(state: unknown): string[] | undefined {
    if (typeof state === 'object' && state !== null && 'selectedProductIds' in state
        && Array.isArray(state.selectedProductIds)) {
        return state.selectedProductIds.filter((id): id is string => typeof id === 'string');
    }
    return undefined;
}
