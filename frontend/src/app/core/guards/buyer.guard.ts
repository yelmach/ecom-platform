import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { AuthService } from '../services/auth.service';

export const buyerGuard: CanActivateFn = () => {
  const user = inject(AuthService).currentUser();
  const router = inject(Router);

  if (!user) {
    return router.createUrlTree(['/login'], { queryParams: { returnTo: 'cart' } });
  }
  return user.role === 'CLIENT' ? true : router.createUrlTree(['/shop']);
};
