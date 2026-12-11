import { ComponentFixture, fakeAsync, TestBed, tick } from '@angular/core/testing';
import { signal } from '@angular/core';
import { ANIMATION_MODULE_TYPE } from '@angular/platform-browser/animations';
import { MatDialog } from '@angular/material/dialog';
import { provideRouter, Router } from '@angular/router';
import { of, Subject, throwError } from 'rxjs';

import { ProductList } from './product-list';
import { App } from '../../../app';
import { AuthService } from '../../../core/services/auth.service';
import { ProductService } from '../../../core/services/product.service';
import { FilterResetService } from '../../../core/services/filter-reset.service';
import { MediaService } from '../../../core/services/media.service';
import { Page, Product, ProductFilters } from '../../../core/models/product';
import { ProductImagesResponse } from '../../../core/models/media';
import { ProductDetails } from '../product-details/product-details';

describe('ProductList Component', () => {
    let component: ProductList;
    let fixture: ComponentFixture<ProductList>;
    let productServiceSpy: jasmine.SpyObj<ProductService>;
    let mediaServiceSpy: jasmine.SpyObj<MediaService>;
    let dialogSpy: jasmine.SpyObj<MatDialog>;

    const mockProduct = {
        id: 'prod-1',
        name: 'Test Product',
        description: 'A great product',
        price: 99.99,
        sellerId: 'seller-123',
        mediaIds: ['media-1'],
    } as Product;

    const mockPage: Page<Product> = {
        content: [mockProduct],
        page: {
            totalElements: 1,
            totalPages: 1,
            size: 20,
            number: 0,
        },

    };

    const mockImagesResponse: ProductImagesResponse = {
        productId: 'prod-1',
        images: [{ id: 'media-1', url: 'http://example.com/image.jpg' }],
    };

    beforeEach(async () => {
        productServiceSpy = jasmine.createSpyObj('ProductService', ['getAllProduct', 'getCategories']);
        mediaServiceSpy = jasmine.createSpyObj('MediaService', [
            'getProductImages',
            'getPrimaryProductImageUrl',
        ]);
        dialogSpy = jasmine.createSpyObj('MatDialog', ['open']);

        // Setup default successful returns to prevent initialization failures
        productServiceSpy.getAllProduct.and.returnValue(of(mockPage));
        productServiceSpy.getCategories.and.returnValue(of([{ id: 'keyboards', label: 'Keyboards' }]));
        mediaServiceSpy.getProductImages.and.returnValue(of(mockImagesResponse));
        mediaServiceSpy.getPrimaryProductImageUrl.and.returnValue('http://example.com/image.jpg');

        await TestBed.configureTestingModule({
            imports: [ProductList, App],
            providers: [
                provideRouter([{ path: 'shop', component: ProductList }]),
                { provide: AuthService, useValue: { currentUser: signal(null), isAuthenticated: signal(false) } },
                { provide: ProductService, useValue: productServiceSpy },
                { provide: MediaService, useValue: mediaServiceSpy },
                { provide: MatDialog, useValue: dialogSpy },
                { provide: ANIMATION_MODULE_TYPE, useValue: 'NoopAnimations' },
            ],
        }).compileComponents();

        fixture = TestBed.createComponent(ProductList);
        component = fixture.componentInstance;

        // Triggers ngOnInit, which calls loadProducts()
        fixture.detectChanges();
    });

    it('should create the component and load initial products', () => {
        expect(component).toBeTruthy();
        expect(productServiceSpy.getAllProduct).toHaveBeenCalledWith(0, 20, {});

        // Verify state after initialization
        expect(component.products()).toEqual([mockProduct]);
        expect(component.currentPage()).toBe(1); // Incremented after load
        expect(component.isLast()).toBeTrue();
        expect(component.loading()).toBeFalse();

        // Verify image loading behavior
        expect(mediaServiceSpy.getProductImages).toHaveBeenCalledWith('prod-1');
        expect(component.productImageUrls()['prod-1']).toBe('http://example.com/image.jpg');
    });

    it('shows loaded categories and labels legacy products', () => {
        const select: HTMLSelectElement = fixture.nativeElement.querySelector('select[formControlName="category"]');
        expect(Array.from(select.options, (option) => option.textContent?.trim())).toEqual(['All categories', 'Keyboards']);
        expect(fixture.nativeElement.querySelector('.product-category').textContent.trim()).toBe('Uncategorized');
    });

    it('scrolls to the filter panel when opened and moves focus to the results on apply', async () => {
        const shell = TestBed.createComponent(App);
        shell.detectChanges();
        await TestBed.inject(Router).navigateByUrl('/shop');
        await shell.whenStable();
        shell.detectChanges();

        const toggle: HTMLButtonElement = shell.nativeElement.querySelector('.filter-toggle');
        const content: HTMLElement = shell.nativeElement.querySelector('.app-content');
        const scrollTo = spyOn(content, 'scrollTo');
        const panel: HTMLElement = shell.nativeElement.querySelector('#catalog-filter-content');
        const results: HTMLElement = shell.nativeElement.querySelector('.catalog-results');
        const search = panel.querySelector<HTMLInputElement>('input[type="search"]')!;
        expect(toggle.getAttribute('aria-expanded')).toBe('false');

        toggle.click();
        shell.detectChanges();
        expect(scrollTo).toHaveBeenCalledOnceWith(0, 0);
        expect(panel.classList.contains('is-expanded')).toBeTrue();
        search.focus();
        expect(document.activeElement).toBe(search);
        search.value = 'keyboard';
        search.dispatchEvent(new Event('input', { bubbles: true }));
        search.form?.requestSubmit();
        shell.detectChanges();

        expect(toggle.getAttribute('aria-expanded')).toBe('false');
        expect(panel.classList.contains('is-expanded')).toBeFalse();
        expect(search.value).toBe('keyboard');
        expect(document.activeElement).toBe(results);
    });

    it('applies filters through the form, resets pagination, and reuses filters on later pages', () => {
        const firstPage = { ...mockPage, page: { ...mockPage.page, totalPages: 2 } };
        const secondProduct = { ...mockProduct, id: 'prod-2' };
        const secondPage = { ...mockPage, content: [secondProduct], page: { ...firstPage.page, number: 1 } };
        productServiceSpy.getAllProduct.and.returnValues(of(firstPage), of(secondPage));
        component.filtersForm.setValue({ q: '  Mechanical key ', category: 'keyboards', minPrice: 0,
            maxPrice: 100, sort: 'priceDesc' });

        fixture.nativeElement.querySelector('app-filter-sidebar form')
            .dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
        const filters: ProductFilters = { q: 'Mechanical key', category: 'keyboards', minPrice: 0, maxPrice: 100, sort: 'priceDesc' };
        expect(productServiceSpy.getAllProduct).toHaveBeenCalledWith(0, 20, filters);
        expect(component.products()).toEqual([mockProduct]);

        component.loadProducts();
        expect(productServiceSpy.getAllProduct).toHaveBeenCalledWith(1, 20, filters);
        expect(component.products()).toEqual([mockProduct, secondProduct]);
        expect(component.isLast()).toBeTrue();
    });

    it('ignores results from superseded searches and clears search from the first page', () => {
        const stalePage = new Subject<Page<Product>>();
        const emptyPage: Page<Product> = { content: [], page: { ...mockPage.page, totalPages: 0, totalElements: 0 } };
        productServiceSpy.getAllProduct.and.returnValues(stalePage, of(emptyPage), of(mockPage));
        component.filtersForm.controls.q.setValue('old');
        component.applyFilters();
        component.filtersForm.controls.q.setValue('new');
        component.applyFilters();
        stalePage.next(mockPage);
        fixture.detectChanges();
        expect(component.products()).toEqual([]);
        expect(fixture.nativeElement.textContent).toContain('No products found.');

        component.clearFilters();
        expect(component.filtersForm.controls.q.value).toBe('');
        expect(productServiceSpy.getAllProduct.calls.mostRecent().args).toEqual([0, 20, {
            q: undefined, category: undefined, minPrice: undefined, maxPrice: undefined, sort: undefined,
        }]);
        expect(component.products()).toEqual([mockProduct]);
    });

    it('clears the keyword and category from the filter panel and from the header', () => {
        component.filtersForm.patchValue({ q: 'keyboard', category: 'keyboards' });
        component.applyFilters();

        component.clearFilters();
        expect(component.filtersForm.controls.q.value).toBe('');
        expect(productServiceSpy.getAllProduct.calls.mostRecent().args).toEqual([0, 20, {
            q: undefined, category: undefined, minPrice: undefined, maxPrice: undefined, sort: undefined,
        }]);

        component.filtersForm.patchValue({ q: 'keyboard', category: 'keyboards' });
        component.applyFilters();
        TestBed.inject(FilterResetService).reset();
        expect(component.filtersForm.controls.q.value).toBe('');
        expect(productServiceSpy.getAllProduct.calls.mostRecent().args).toEqual([0, 20, {
            q: undefined, category: undefined, minPrice: undefined, maxPrice: undefined, sort: undefined,
        }]);
    });

    it('only searches for typed keywords when the filter form is submitted', fakeAsync(() => {
        productServiceSpy.getAllProduct.calls.reset();
        component.filtersForm.controls.category.setValue('keyboards');
        const search: HTMLInputElement = fixture.nativeElement.querySelector('input[formControlName="q"]');
        search.value = 'mech';
        search.dispatchEvent(new Event('input', { bubbles: true }));
        tick(300);
        expect(productServiceSpy.getAllProduct).not.toHaveBeenCalled();

        search.form?.requestSubmit();
        expect(productServiceSpy.getAllProduct).toHaveBeenCalledTimes(1);
        expect(productServiceSpy.getAllProduct).toHaveBeenCalledWith(0, 20,
            jasmine.objectContaining({ q: 'mech', category: 'keyboards' }));
    }));

    it('keeps the current results when the browser reports an unfinished price', () => {
        productServiceSpy.getAllProduct.calls.reset();
        const input: HTMLInputElement = fixture.nativeElement.querySelector('input[formControlName="minPrice"]');
        const validity = spyOnProperty(input, 'validity', 'get').and.returnValue({ badInput: true } as ValidityState);
        expect(component.filtersForm.controls.minPrice.value).toBeNull();

        input.form?.requestSubmit();
        fixture.detectChanges();
        expect(fixture.nativeElement.querySelector('.filter-error').textContent).toContain('Enter a valid price.');
        expect(productServiceSpy.getAllProduct).not.toHaveBeenCalled();
        expect(component.products()).toEqual([mockProduct]);

        validity.and.callThrough();
        input.form?.requestSubmit();
        expect(component.filterError()).toBe('');
        expect(productServiceSpy.getAllProduct).toHaveBeenCalledOnceWith(0, 20,
            jasmine.objectContaining({ minPrice: undefined }));
    });

    it('shows reversed bounds and allows retry after a request fails', () => {
        productServiceSpy.getAllProduct.calls.reset();
        const applied = jasmine.createSpy('applied');
        component.filtersApplied.subscribe(applied);
        component.filtersForm.patchValue({ minPrice: 50, maxPrice: 10 });
        component.applyFilters();
        expect(component.filterError()).toContain('Maximum price');
        expect(applied).not.toHaveBeenCalled();
        expect(productServiceSpy.getAllProduct).not.toHaveBeenCalled();

        productServiceSpy.getAllProduct.and.returnValues(throwError(() => new Error('offline')), of(mockPage));
        component.filtersForm.patchValue({ maxPrice: 100 });
        component.applyFilters();
        fixture.detectChanges();
        expect(fixture.nativeElement.textContent).toContain('Products could not be loaded.');
        component.loadProducts();
        expect(component.loadError()).toBeFalse();
        expect(component.products()).toEqual([mockProduct]);
    });

    describe('Pagination Logic', () => {
        it('should not load more if currently loading', () => {
            productServiceSpy.getAllProduct.calls.reset();
            component.loading.set(true);
            component.loadProducts();
            expect(productServiceSpy.getAllProduct).not.toHaveBeenCalled();
        });

        it('should not load more if on the last page', () => {
            productServiceSpy.getAllProduct.calls.reset();
            component.isLast.set(true);
            component.loadProducts();
            expect(productServiceSpy.getAllProduct).not.toHaveBeenCalled();
        });
    });

    describe('UI Actions', () => {
        it('should open product details dialog', () => {
            component.openProductDetails(mockProduct);
            expect(dialogSpy.open).toHaveBeenCalledWith(ProductDetails, {
                data: mockProduct,
                width: '550px',
            });
        });
    });

    describe('Image Retrieval', () => {
        it('should return a placeholder URL if image is not loaded', () => {
            const missingProduct = { ...mockProduct, id: 'missing-1', name: 'Unknown Item' } as Product;
            expect(component.getProductImageUrl(missingProduct)).toBe('https://placehold.co/300x200/222/666?text=Unknown Item');
        });
    });
});
