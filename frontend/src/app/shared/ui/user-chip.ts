import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { UserRef } from '../../core/api/api.models';

const COLORS = ['var(--od-c1)', 'var(--od-c2)', 'var(--od-c4)', 'var(--od-c5)', 'var(--od-c3)', 'var(--od-c6)'];

/** A person: initials in a coloured circle and the display name. Email only when the server revealed it (staff). */
@Component({
  selector: 'od-user',
  template: `
    @if (user(); as u) {
      <span class="chip">
        <span class="avatar" aria-hidden="true" [style.background]="color()">{{ initials() }}</span>
        <span class="text">
          <span class="name od-truncate">{{ u.displayName }}</span>
          @if (showEmail() && u.email) {
            <span class="mail od-muted od-small od-truncate">{{ u.email }}</span>
          }
        </span>
      </span>
    } @else {
      <span class="od-muted">{{ emptyLabel() }}</span>
    }
  `,
  styles: `
    :host { display: inline-block; min-width: 0; max-width: 100%; }
    .chip { display: inline-flex; align-items: center; gap: 8px; min-width: 0; max-width: 100%; }
    .avatar { flex: none; width: 24px; height: 24px; border-radius: 50%; display: grid; place-items: center; font-size: 10.5px; font-weight: 700; color: #fff; text-shadow: 0 0 1px rgb(0 0 0 / 35%); }
    .text { display: flex; flex-direction: column; min-width: 0; line-height: 1.25; }
    .name { font-weight: 500; }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class UserChipComponent {
  readonly user = input<Pick<UserRef, 'displayName' | 'email'> | null | undefined>(null);
  readonly showEmail = input(false);
  readonly emptyLabel = input('Unassigned');
  protected readonly initials = computed(() => {
    const parts = (this.user()?.displayName ?? '').trim().split(/\s+/).filter(Boolean);
    return ((parts[0]?.[0] ?? '') + (parts.length > 1 ? parts[parts.length - 1][0] : '')).toUpperCase();
  });
  protected readonly color = computed(() => {
    const name = this.user()?.displayName ?? '';
    let hash = 0;
    for (const ch of name) {
      hash = (hash * 31 + ch.charCodeAt(0)) >>> 0;
    }
    return COLORS[hash % COLORS.length];
  });
}
