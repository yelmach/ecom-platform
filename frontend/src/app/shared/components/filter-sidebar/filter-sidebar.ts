import { Component, input, output } from '@angular/core';
import { FormGroup, ReactiveFormsModule } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatIcon } from '@angular/material/icon';
import { ProductCategory } from '../../../core/models/product';

@Component({
  selector: 'app-filter-sidebar',
  imports: [ReactiveFormsModule, MatButtonModule, MatIcon],
  templateUrl: './filter-sidebar.html',
  styleUrl: './filter-sidebar.scss',
})
export class FilterSidebar {
  readonly filtersForm = input.required<FormGroup>();
  readonly categories = input.required<readonly ProductCategory[]>();
  readonly categoriesFailed = input(false);
  readonly filterError = input('');
  readonly applyFilters = output<boolean>();
  readonly clearFilters = output<void>();
  readonly retryCategories = output<void>();
  readonly expanded = input(false);
}
