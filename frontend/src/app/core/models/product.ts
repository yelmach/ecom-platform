export interface Product {
    id: string;
    name: string;
    description: string;
    category?: string | null;
    price: number;
    quantity: number;
    mediaIds : string[];
    sellerId: string;
    createdAt: Date;
    updatedAt: Date;
}

export interface ProductFormData {
    name : string;
    description: string;
    category: string;
    price: number;
    quantity : number;
    mediaIds : string[];
}

export interface ProductUpdateData {
    name?: string;
    description?: string;
    category?: string;
    price?: number;
    quantity?: number;
    mediaIds?: string[];
}

export interface ProductCategory {
    id: string;
    label: string;
}

export interface ProductFilters {
    q?: string;
    category?: string;
    minPrice?: number;
    maxPrice?: number;
    sort?: 'newest' | 'priceAsc' | 'priceDesc';
}

export interface Page<T> {
    content: T[];
    page: {
        totalElements: number;
        totalPages: number;
        size: number;
        number: number;
    };
}
