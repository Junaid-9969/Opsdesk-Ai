import { ChangeDetectionStrategy, Component, computed, input } from '@angular/core';
import { Priority, SlaState, TicketStatus } from '../../core/api/api.models';
import { SLA_LABELS, STATUS_LABELS, labelize } from '../labels';
import { IconComponent } from './icon';

type Tone = '' | 'success' | 'warning' | 'danger' | 'info' | 'primary';

const STATUS_TONE: Record<TicketStatus, Tone> = {
  NEW: 'info',
  TRIAGED: 'info',
  IN_PROGRESS: 'primary',
  WAITING_FOR_USER: 'warning',
  RESOLVED: 'success',
  CLOSED: '',
  REOPENED: 'danger',
};

const PRIORITY_TONE: Record<Priority, { tone: Tone; icon: string }> = {
  CRITICAL: { tone: 'danger', icon: 'keyboard_double_arrow_up' },
  HIGH: { tone: 'warning', icon: 'keyboard_arrow_up' },
  MEDIUM: { tone: 'info', icon: 'drag_handle' },
  LOW: { tone: '', icon: 'keyboard_arrow_down' },
};

const SLA_TONE: Record<SlaState, { tone: Tone; icon: string }> = {
  ON_TRACK: { tone: 'success', icon: 'schedule' },
  AT_RISK: { tone: 'warning', icon: 'warning' },
  BREACHED: { tone: 'danger', icon: 'error' },
  PAUSED: { tone: '', icon: 'pause_circle' },
  MET: { tone: 'success', icon: 'check_circle' },
  NONE: { tone: '', icon: 'remove' },
};

@Component({
  selector: 'od-status',
  template: '<span class="od-badge" [class]="cls()">{{ label() }}</span>',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class StatusBadgeComponent {
  readonly status = input.required<TicketStatus>();
  /** Requesters see "Waiting for you"; staff see the neutral wording. */
  readonly staff = input(false);
  protected readonly label = computed(() =>
    this.staff() && this.status() === 'WAITING_FOR_USER' ? 'Waiting for requester' : STATUS_LABELS[this.status()],
  );
  protected readonly cls = computed(() => {
    const tone = STATUS_TONE[this.status()];
    return tone ? `od-badge--${tone}` : '';
  });
}

@Component({
  selector: 'od-priority',
  imports: [IconComponent],
  template: '<span class="od-badge" [class]="cls()"><od-icon [name]="icon()" [size]="14" />{{ label() }}</span>',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class PriorityBadgeComponent {
  readonly priority = input.required<Priority>();
  protected readonly label = computed(() => labelize(this.priority()));
  protected readonly icon = computed(() => PRIORITY_TONE[this.priority()].icon);
  protected readonly cls = computed(() => {
    const tone = PRIORITY_TONE[this.priority()].tone;
    return tone ? `od-badge--${tone}` : '';
  });
}

@Component({
  selector: 'od-sla',
  imports: [IconComponent],
  template: '<span class="od-badge" [class]="cls()"><od-icon [name]="icon()" [size]="14" />{{ label() }}</span>',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class SlaBadgeComponent {
  readonly state = input.required<SlaState>();
  protected readonly label = computed(() => SLA_LABELS[this.state()]);
  protected readonly icon = computed(() => SLA_TONE[this.state()].icon);
  protected readonly cls = computed(() => {
    const tone = SLA_TONE[this.state()].tone;
    return tone ? `od-badge--${tone}` : '';
  });
}

