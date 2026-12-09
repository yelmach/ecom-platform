import { TestBed } from '@angular/core/testing';
import { HttpClientTestingModule, HttpTestingController } from '@angular/common/http/testing';
import { ProductService } from './product.service';
import { Page, Product, ProductFormData, ProductUpdateData } from '../models/product';

describe('ProductService', () => {
    let service: ProductService;
    let httpTestingController: HttpTestingController;

    // Mock data to be used across tests
    const mockProduct = {
        id: '1',
        name: 'Test Product',
        description: 'A great product',
        price: 99.99,
    } as Product;

    const mockPage = {
        content: [mockProduct],
        page: {
            totalElements: 1,
            totalPages: 1,
            size: 10,
            number: 0,
        },
    } as Page<Product>;

    beforeEach(() => {
        TestBed.configureTestingModule({
            imports: [HttpClientTestingModule],
            providers: [ProductService],
        });

        service = TestBed.inject(ProductService);
        httpTestingController = TestBed.inject(HttpTestingController);
    });

    afterEach(() => {
        // Ensure that there are no outstanding requests after each test
        httpTestingController.verify();
    });

    it('should be created', () => {
        expect(service).toBeTruthy();
    });

    describe('#getAllProduct', () => {
        it('should send a GET request with default pagination params', () => {
            service.getAllProduct().subscribe((page) => {
                expect(page).toEqual(mockPage);
            });

            const req = httpTestingController.expectOne('/products?page=0&size=20');
            expect(req.request.method).toBe('GET');
            req.flush(mockPage);
        });

        it('should send a GET request with custom pagination params', () => {
            service.getAllProduct(2, 20).subscribe((page) => {
                expect(page).toEqual(mockPage);
            });

            const req = httpTestingController.expectOne('/products?page=2&size=20');
            expect(req.request.method).toBe('GET');
            req.flush(mockPage);
        });
    });

    describe('#getMyProducts', () => {
        it('should send a GET request to /me endpoint with pagination', () => {
            service.getMyProducts(1, 15).subscribe((page) => {
                expect(page).toEqual(mockPage);
            });

            const req = httpTestingController.expectOne('/products/me?page=1&size=15');
            expect(req.request.method).toBe('GET');
            req.flush(mockPage);
        });
    });

    it('sends combined filters, keeps zero bounds, and encodes literal search text', () => {
        service.getAllProduct(1, 20, {
            q: '  USB (C+) & Cable  ', category: 'accessories', minPrice: 0,
            maxPrice: 50.25, sort: 'priceAsc',
        }).subscribe();

        const request = httpTestingController.expectOne((req) => req.url === '/products');
        expect(request.request.params.get('q')).toBe('USB (C+) & Cable');
        expect(request.request.params.get('category')).toBe('accessories');
        expect(request.request.params.get('minPrice')).toBe('0');
        expect(request.request.params.get('maxPrice')).toBe('50.25');
        expect(request.request.params.get('sort')).toBe('priceAsc');
        expect(request.request.urlWithParams).toContain('%2B');
        expect(request.request.urlWithParams).toContain('%26');
        request.flush(mockPage);
    });

    it('fetches the category options from the public endpoint', () => {
        const categories = [{ id: 'desktop-pcs', label: 'Desktop PCs' }];
        service.getCategories().subscribe((result) => expect(result).toEqual(categories));
        httpTestingController.expectOne('/products/categories').flush(categories);
    });

    describe('#getSingleProduct', () => {
        it('should send a GET request for a specific product ID', () => {
            const productId = '123';
            service.getSingleProduct(productId).subscribe((product) => {
                expect(product).toEqual(mockProduct);
            });

            const req = httpTestingController.expectOne(`/products/${productId}`);
            expect(req.request.method).toBe('GET');
            req.flush(mockProduct);
        });
    });

    describe('#createProduct', () => {
        it('should send a POST request with product data', () => {
            const formData = { name: 'New Product', price: 50 } as ProductFormData;

            service.createProduct(formData).subscribe((product) => {
                expect(product).toEqual(mockProduct);
            });

            const req = httpTestingController.expectOne('/products');
            expect(req.request.method).toBe('POST');
            expect(req.request.body).toEqual(formData);
            req.flush(mockProduct);
        });
    });

    describe('#updateProduct', () => {
        it('should send a PUT request with product ID and update data', () => {
            const updateData = { name: 'Updated Product' } as ProductUpdateData;

            service.updateProduct('123', updateData).subscribe((product) => {
                expect(product).toEqual(mockProduct);
            });

            const req = httpTestingController.expectOne('/products/123');
            expect(req.request.method).toBe('PUT');
            expect(req.request.body).toEqual(updateData);
            req.flush(mockProduct);
        });
    });

    describe('#deleteProduct', () => {
        it('should send a DELETE request for a specific product ID', () => {
            service.deleteProduct('123').subscribe();

            const req = httpTestingController.expectOne('/products/123');
            expect(req.request.method).toBe('DELETE');
            req.flush(null);
        });
    });
});