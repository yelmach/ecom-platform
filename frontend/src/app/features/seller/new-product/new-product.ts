import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, OnInit, signal } from '@angular/core';
import { ReactiveFormsModule, FormGroup, FormControl, Validators } from '@angular/forms';
import { ActivatedRoute, Router } from '@angular/router';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatIcon, MatIconModule } from '@angular/material/icon';
import { MatButtonModule } from '@angular/material/button';
import { finalize, map, Observable, of, switchMap, tap } from 'rxjs';
import { ProductService } from '../../../core/services/product.service';
import { Product, ProductCategory } from '../../../core/models/product';
import { MediaService } from '../../../core/services/media.service';

interface ImagePreview {
  file: File | null;
  url: string;
  mediaId?: string;
}

@Component({
  selector: 'app-new-product',
  imports: [ReactiveFormsModule, MatFormFieldModule, MatInputModule, MatIconModule, MatButtonModule, MatIcon],
  templateUrl: './new-product.html',
  styleUrl: './new-product.scss',
})
export class NewProduct implements OnInit {
  private readonly productService = inject(ProductService);
  private readonly mediaService = inject(MediaService);
  private readonly router = inject(Router);
  private readonly route = inject(ActivatedRoute);

  readonly isEditMode = signal(false);
  private editProductId = '';

  readonly isSubmitting = signal(false);
  readonly submitError = signal('');
  readonly fieldErrors = signal<{ [key: string]: string }>({});
  readonly images = signal<ImagePreview[]>([]);
  readonly imageError = signal('');
  readonly isDragging = signal(false);
  readonly categories = signal<ProductCategory[]>([]);
  readonly categoriesFailed = signal(false);
  readonly initialCategory = signal('');
  private readonly initialEditSignature = signal<string | null>(null);

  readonly productForm = new FormGroup({
    name: new FormControl('', {
      nonNullable: true,
      validators: [Validators.required, Validators.maxLength(120), Validators.pattern(/\S/)],
    }),
    description: new FormControl('', {
      nonNullable: true,
      validators: [Validators.maxLength(2000)],
    }),
    category: new FormControl('', { nonNullable: true, validators: [Validators.required] }),
    price: new FormControl<number | null>(null, {
      validators: [Validators.required, Validators.min(0.01)],
    }),
    quantity: new FormControl<number | null>(null, {
      validators: [Validators.required, Validators.min(0), Validators.pattern(/^\d+$/)],
    }),
  });

  ngOnInit() {
    this.loadCategories();
    const id = this.route.snapshot.paramMap.get('id');
    if (id) {
      this.isEditMode.set(true);
      this.editProductId = id;
      this.productService.getSingleProduct(id).subscribe((product: Product) => {
        const category = product.category ?? '';
        this.initialCategory.set(category);
        this.productForm.patchValue({
          name: product.name,
          description: product.description,
          category,
          price: product.price,
          quantity: product.quantity,
        });
        this.loadExistingImages(product);
      });
    }
  }

  loadCategories(): void {
    this.categoriesFailed.set(false);
    this.productService.getCategories().subscribe({
      next: (categories) => this.categories.set(categories),
      error: () => this.categoriesFailed.set(true),
    });
  }

  onFileSelected(event: Event): void {
    const input = event.target as HTMLInputElement;
    if (input.files) {
      this.addFiles(Array.from(input.files));
      input.value = '';
    }
  }

  onDragOver(event: DragEvent): void {
    event.preventDefault();
    this.isDragging.set(true);
  }

  onDragLeave(event: DragEvent): void {
    event.preventDefault();
    this.isDragging.set(false);
  }

  onDrop(event: DragEvent): void {
    event.preventDefault();
    this.isDragging.set(false);
    if (event.dataTransfer?.files) {
      this.addFiles(Array.from(event.dataTransfer.files));
    }
  }

  removeImage(index: number): void {
    if (this.isSubmitting()) return;
    const updated = this.images().filter((_, i) => i !== index);
    this.images.set(updated);
  }

  onSubmit(): void {
    if (this.isSubmitting()) return;
    this.fieldErrors.set({});
    this.submitError.set('');

    if (this.productForm.invalid) {
      return;
    }
    if (this.isEditMode() && !this.hasUnsavedChanges()) {
      return;
    }

    const formValue = this.productForm.getRawValue();

    this.isSubmitting.set(true);

    if (this.isEditMode()) {
      const basePayload = {
        name: formValue.name,
        description: formValue.description,
        price: formValue.price!,
        quantity: formValue.quantity!,
        ...(formValue.category && formValue.category !== this.initialCategory()
          ? { category: formValue.category }
          : {}),
      };

      this.resolveEditMediaIds()
        .pipe(
          switchMap((mediaIds) =>
            this.productService.updateProduct(this.editProductId, { ...basePayload, mediaIds })),
          finalize(() => this.isSubmitting.set(false)),
        )
        .subscribe({
          next: () => {
            void this.router.navigateByUrl('/seller');
          },
          error: (error: HttpErrorResponse) => this.handleSubmitError(error),
        });
    } else {
      const payload = {
        name: formValue.name,
        description: formValue.description,
        category: formValue.category,
        price: formValue.price!,
        quantity: formValue.quantity!,
        mediaIds: [] as string[],
      };

      this.productService.createProduct(payload)
        .pipe(
          switchMap((createdProduct) => {
            // A later upload failure must not create a second product on retry.
            this.editProductId = createdProduct.id;
            this.isEditMode.set(true);
            this.initialCategory.set(createdProduct.category ?? '');
            this.captureInitialEditState(createdProduct, []);
            const files = this.images().filter((image) => image.file).map((image) => image.file!);
            if (!files.length) {
              return of(createdProduct);
            }

            return this.mediaService.uploadProductImages(createdProduct.id, files).pipe(
              tap((response) => this.rememberUploadedImages(response.images)),
              switchMap((uploadResponse) =>
                this.productService.updateProduct(createdProduct.id, {
                  mediaIds: uploadResponse.images.map((image) => image.id),
                }),
              ),
            );
          }),
          finalize(() => this.isSubmitting.set(false)),
        )
        .subscribe({
          next: () => {
            void this.router.navigateByUrl('/seller');
          },
          error: (error: HttpErrorResponse) => this.handleSubmitError(error),
        });
    }
  }

  cancel(): void {
    void this.router.navigateByUrl('/seller');
  }

  getErrorMessage(fieldName: string): string {
    const backendError = this.fieldErrors()[fieldName];
    if (backendError) {
      return backendError;
    }

    const field = this.productForm.get(fieldName);
    if (!field || field.valid || field.untouched) {
      return '';
    }

    const errors = field.errors;
    if (!errors) {
      return '';
    }

    if (errors['required']) {
      return `${fieldName} is required`;
    }
    if (errors['maxlength']) {
      return `${fieldName} must not exceed ${errors['maxlength'].requiredLength} characters`;
    }
    if (errors['pattern']) {
      return fieldName === 'quantity' ? 'Quantity must be a whole number' : 'Name cannot be blank';
    }
    if (errors['min']) {
      return `${fieldName} must be at least ${errors['min'].min}`;
    }

    return '';
  }

  isSubmitDisabled(): boolean {
    if (this.isSubmitting() || this.productForm.invalid) {
      return true;
    }

    if (!this.isEditMode()) {
      return false;
    }

    return !this.hasUnsavedChanges();
  }

  private addFiles(files: File[]): void {
    if (this.isSubmitting()) return;
    this.imageError.set('');

    const allowedTypes = new Set(['image/png', 'image/jpeg']);
    const currentImages = this.images();
    const slotsLeft = 5 - currentImages.length;

    if (slotsLeft <= 0) {
      this.imageError.set('Maximum 5 images are allowed.');
      return;
    }

    const validFiles = files
      .filter((file) => allowedTypes.has(file.type))
      .filter((file) => file.size > 0 && file.size <= 2 * 1024 * 1024)
      .slice(0, slotsLeft);

    if (validFiles.length < files.length) {
      this.imageError.set('Only non-empty PNG/JPG images up to 2MB are accepted. Max 5 images.');
    }

    const newPreviews = validFiles.map((file) => ({
      file,
      url: URL.createObjectURL(file),
    }));

    this.images.set([...currentImages, ...newPreviews]);
  }

  private loadExistingImages(product: Product): void {
    this.mediaService.getProductImages(product.id).subscribe({
      next: (response) => {
        const existingImages: ImagePreview[] = this.mediaService
          .getOrderedProductImages(response, product.mediaIds)
          .map((image) => ({
            file: null,
            url: image.url,
            mediaId: image.id,
          }));

        this.images.set(existingImages);
        this.captureInitialEditState(product, existingImages);
      },
      error: () => {
        this.images.set([]);
        this.captureInitialEditState(product, []);
      },
    });
  }

  private resolveEditMediaIds(): Observable<string[]> {
    const existingMediaIds = this.getCurrentReferencedMediaIds();

    const newFiles = this.images()
      .filter((image) => image.file)
      .map((image) => image.file!) as File[];

    if (!newFiles.length) {
      return of(existingMediaIds);
    }

    return this.mediaService.uploadProductImages(this.editProductId, newFiles).pipe(
      tap((response) => this.rememberUploadedImages(response.images)),
      map((uploadResponse) => [
        ...existingMediaIds,
        ...uploadResponse.images.map((image) => image.id),
      ]),
    );
  }

  private rememberUploadedImages(uploaded: { id: string; url: string }[]): void {
    let index = 0;
    this.images.update((images) => images.map((image) => {
      if (!image.file) return image;
      const saved = uploaded[index++];
      return { file: null, mediaId: saved.id, url: saved.url };
    }));
  }

  private handleSubmitError(error: HttpErrorResponse): void {
    if (error.error?.details && Object.keys(error.error.details).length > 0) {
      const details = error.error.details;
      this.fieldErrors.set(details);

      Object.keys(details).forEach((fieldName) => {
        const control = this.productForm.get(fieldName);
        if (control) {
          control.setErrors({ backend: details[fieldName] });
          control.markAsTouched();
        }
      });
      return;
    }

    if (error.error?.message) {
      this.submitError.set(error.error.message);
      return;
    }

    if (error.status === 403) {
      this.submitError.set('Seller permission is required. Please sign in again with a seller account.');
      return;
    }

    if (error.status === 503) {
      this.submitError.set('A required service is unavailable. Please try again later.');
      return;
    }

    this.submitError.set(this.isEditMode() ? 'Failed to update product' : 'Failed to create product');
  }

  private hasUnsavedChanges(): boolean {
    const initialSignature = this.initialEditSignature();
    if (!initialSignature) {
      return false;
    }

    if (this.images().some((image) => !!image.file)) {
      return true;
    }

    const formValue = this.productForm.getRawValue();
    const currentSignature = this.toStateSignature(
      formValue.name,
      formValue.description,
      formValue.category,
      formValue.price,
      formValue.quantity,
      this.getCurrentReferencedMediaIds(),
    );

    return currentSignature !== initialSignature;
  }

  private captureInitialEditState(product: Product, existingImages: ImagePreview[]): void {
    const initialMediaIds = existingImages
      .filter((image) => image.mediaId)
      .map((image) => image.mediaId as string);

    this.initialEditSignature.set(
      this.toStateSignature(
        product.name,
        product.description,
        this.initialCategory(),
        product.price,
        product.quantity,
        initialMediaIds,
      ),
    );
  }

  private getCurrentReferencedMediaIds(): string[] {
    return this.images()
      .filter((image) => image.mediaId)
      .map((image) => image.mediaId as string);
  }

  private toStateSignature(
    name: string,
    description: string,
    category: string,
    price: number | null,
    quantity: number | null,
    mediaIds: string[],
  ): string {
    return JSON.stringify({
      name,
      description,
      category,
      price,
      quantity,
      mediaIds,
    });
  }
}
