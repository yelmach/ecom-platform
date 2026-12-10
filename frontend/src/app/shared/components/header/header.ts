import { Component, effect, inject, input, output, signal } from '@angular/core';
import { RouterLink, RouterLinkActive } from '@angular/router';
import { MatButton, MatIconButton } from '@angular/material/button';
import { MatIcon } from '@angular/material/icon';
import { MatDialog } from '@angular/material/dialog';
import { catchError, of } from 'rxjs';
import { AuthService } from '../../../core/services/auth.service';
import { ProfileDialog } from '../user-profile/user-profile';
import { MediaService } from '../../../core/services/media.service';
import { FilterResetService } from '../../../core/services/filter-reset.service';

@Component({
  selector: 'app-header',
  imports: [RouterLink, RouterLinkActive, MatButton, MatIconButton, MatIcon],
  templateUrl: './header.html',
  styleUrl: './header.scss',
})
export class Header {
  private readonly authService = inject(AuthService);
  private readonly dialog = inject(MatDialog);
  private readonly mediaService = inject(MediaService);
  private readonly filterReset = inject(FilterResetService);
  readonly filtersExpanded = input(false);
  readonly toggleFilters = output<void>();

  currentUser = this.authService.currentUser;
  isAuthenticated = this.authService.isAuthenticated;
  avatarUrl = signal<string | null>(null);

  constructor() {
    effect((onCleanup) => {
      const user = this.currentUser();
      if (!user?.avatarMediaId) {
        this.avatarUrl.set(null);
        return;
      }

      this.avatarUrl.set(null);
      const subscription = this.mediaService.getProfile(user.userId).pipe(
        catchError(() => {
          this.avatarUrl.set(null);
          return of(null);
        }),
      ).subscribe((profile) => {
        this.avatarUrl.set(profile?.avatar?.id === user.avatarMediaId ? profile.avatar.url : null);
      });

      onCleanup(() => subscription.unsubscribe());
    });
  }

  get isSeller(): boolean {
    return this.currentUser()?.role === 'SELLER';
  }

  resetShopFilters(event: MouseEvent): void {
    if (event.button === 0 && !event.ctrlKey && !event.metaKey && !event.shiftKey && !event.altKey) {
      this.filterReset.reset();
    }
  }

  openProfile(): void {
    const dialogRef = this.dialog.open(ProfileDialog, {
      data: this.currentUser(),
      width: '550px',
    });

    dialogRef.afterClosed().subscribe((updatedUser) => {
      if (updatedUser) {
        this.authService.currentUser.set(updatedUser);
      }
    });
  }

  logout(): void {
    this.authService.logout();
  }
}
