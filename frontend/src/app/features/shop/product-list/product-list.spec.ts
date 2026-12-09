import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ANIMATION_MODULE_TYPE } from '@angular/platform-browser/animations';
import { TestbedHarnessEnvironment } from '@angular/cdk/testing/testbed';
import { MatAutocompleteHarness } from '@angular/material/autocomplete/testing';
import { MatDialog } from '@angular/material/dialog';
import { of, Subject, throwError } from 'rxjs';

import { ProductList } from './product-list';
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
            imports: [ProductList],
            providers: [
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

    it('applies filters through the form, resets pagination, and reuses filters on later pages', () => {
        const firstPage = { ...mockPage, page: { ...mockPage.page, totalPages: 2 } };
        const secondProduct = { ...mockProduct, id: 'prod-2' };
        const secondPage = { ...mockPage, content: [secondProduct], page: { ...firstPage.page, number: 1 } };
        productServiceSpy.getAllProduct.and.returnValues(of(mockPage), of(firstPage), of(secondPage));
        component.filtersForm.setValue({ category: 'keyboards', minPrice: 0,
            maxPrice: 100, sort: 'priceDesc' });

        component.searchControl.setValue('  Mechanical key ');
        fixture.nativeElement.querySelector('.catalog-search').dispatchEvent(new Event('submit', { bubbles: true, cancelable: true }));
        expect(productServiceSpy.getAllProduct.calls.mostRecent().args).toEqual([0, 20, { q: 'Mechanical key' }]);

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
        component.searchControl.setValue('old');
        component.applySearch();
        component.searchControl.setValue('new');
        component.applySearch();
        stalePage.next(mockPage);
        fixture.detectChanges();
        expect(component.products()).toEqual([]);
        expect(fixture.nativeElement.textContent).toContain('No products found.');

        component.clearSearch();
        expect(component.searchControl.value).toBe('');
        expect(productServiceSpy.getAllProduct.calls.mostRecent().args).toEqual([0, 20, { q: undefined }]);
        expect(component.products()).toEqual([mockProduct]);
    });

    it('keeps an applied keyword when clearing filters and resets both from the header', () => {
        component.searchControl.setValue('keyboard');
        component.applySearch();
        component.filtersForm.patchValue({ category: 'keyboards' });
        component.applyFilters();

        component.clearFilters();
        expect(productServiceSpy.getAllProduct.calls.mostRecent().args).toEqual([0, 20, {
            q: 'keyboard', category: undefined, minPrice: undefined, maxPrice: undefined, sort: undefined,
        }]);

        TestBed.inject(FilterResetService).reset();
        expect(component.searchControl.value).toBe('');
        expect(productServiceSpy.getAllProduct.calls.mostRecent().args).toEqual([0, 20, {
            category: undefined, minPrice: undefined, maxPrice: undefined, sort: undefined,
        }]);
    });

    it('suggests matching names and searches when a suggestion is selected', async () => {
        const suggestedProduct = { ...mockProduct, id: 'prod-2', name: 'Mechanical Keyboard' };
        productServiceSpy.getAllProduct.and.returnValue(of({
            ...mockPage, content: [suggestedProduct, { ...suggestedProduct, id: 'prod-3' }],
        }));
        const autocomplete = await TestbedHarnessEnvironment.loader(fixture).getHarness(MatAutocompleteHarness);
        await autocomplete.enterText('mech');
        expect(productServiceSpy.getAllProduct.calls.mostRecent().args).toEqual([0, 6, { q: 'mech' }]);
        expect(component.products()).toEqual([mockProduct]);
        const options = await autocomplete.getOptions();
        expect(await Promise.all(options.map((option) => option.getText()))).toEqual(['Mechanical Keyboard']);

        await options[0].click();
        expect(productServiceSpy.getAllProduct).toHaveBeenCalledWith(0, 20, { q: 'Mechanical Keyboard' });
    });

    it('shows reversed bounds and allows retry after a request fails', () => {
        productServiceSpy.getAllProduct.calls.reset();
        component.filtersForm.patchValue({ minPrice: 50, maxPrice: 10 });
        component.applyFilters();
        expect(component.filterError()).toContain('Maximum price');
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
