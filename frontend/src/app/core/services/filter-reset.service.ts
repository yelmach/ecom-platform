import { Injectable } from '@angular/core';
import { Subject } from 'rxjs';

@Injectable({ providedIn: 'root' })
export class FilterResetService {
  private readonly resetRequests = new Subject<void>();
  readonly resetRequested$ = this.resetRequests.asObservable();

  reset(): void {
    this.resetRequests.next();
  }
}
 