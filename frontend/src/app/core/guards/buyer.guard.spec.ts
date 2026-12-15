import { TestBed } from '@angular/core/testing';
import { ActivatedRouteSnapshot, provideRouter, Router, RouterStateSnapshot } from '@angular/router';
import { buyerGuard } from './buyer.guard';
import { AuthService } from '../services/auth.service';
import { UserRole } from '../models/user';

describe('buyerGuard', () => {
  let role: UserRole | null;

  beforeEach(() => {
    role = null;
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        { provide: AuthService, useValue: { currentUser: () => role ? { role } : null } },
      ],
    });
  });

  it('prompts guests to sign in and returns buyers to the cart after login', () => {
    expect(result()).toEqual(TestBed.inject(Router).parseUrl('/login?next=cart'));
  });

  it('blocks sellers and allows clients', () => {
    role = 'SELLER';
    expect(result()).toEqual(TestBed.inject(Router).parseUrl('/shop'));
    role = 'CLIENT';
    expect(result()).toBeTrue();
  });

  function result() {
    return TestBed.runInInjectionContext(() =>
      buyerGuard({} as ActivatedRouteSnapshot, {} as RouterStateSnapshot),
    );
  }
});
