import { HttpClient, HttpParams } from '@angular/common/http';
import { inject, Injectable } from '@angular/core';
import { Page, Product, ProductCategory, ProductFilters, ProductFormData, ProductUpdateData } from '../models/product';
import { Observable } from 'rxjs';

@Injectable({
  providedIn: 'root',
})
export class ProductService {
  private readonly http = inject(HttpClient);

  getAllProduct(page = 0, size = 20, filters: ProductFilters = {}): Observable<Page<Product>> {
    const params = new HttpParams().set('page', page).set('size', size).appendAll({
      ...(filters.q?.trim() ? { q: filters.q.trim() } : {}),
      ...(filters.category ? { category: filters.category } : {}),
      ...(filters.minPrice !== undefined ? { minPrice: filters.minPrice } : {}),
      ...(filters.maxPrice !== undefined ? { maxPrice: filters.maxPrice } : {}),
      ...(filters.sort ? { sort: filters.sort } : {}),
    });
    return this.http.get<Page<Product>>('/products', { params });
  }

  getCategories(): Observable<ProductCategory[]> {
    return this.http.get<ProductCategory[]>('/products/categories');
  }

  getMyProducts(page = 0, size = 10): Observable<Page<Product>> {
    const params = new HttpParams().set('page', page).set('size', size);
    return this.http.get<Page<Product>>('/products/me', { params });
  }

  getSingleProduct(productId: string): Observable<Product> {
    return this.http.get<Product>(`/products/${productId}`);
  }

  createProduct(productData: ProductFormData): Observable<Product> {
    return this.http.post<Product>('/products', productData);
  }

  updateProduct(productId: string, productData: ProductUpdateData): Observable<Product> {
    return this.http.put<Product>(`/products/${productId}`, productData);
  }

  deleteProduct(productId: string): Observable<void> {
    return this.http.delete<void>(`/products/${productId}`);
  }
}
