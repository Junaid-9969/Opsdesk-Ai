import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { FormArray, NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MatCheckboxModule } from '@angular/material/checkbox';
import { MAT_DIALOG_DATA, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { firstValueFrom, startWith } from 'rxjs';
import { BusinessCalendar, Priority, SlaPolicy, TicketType } from '../../core/api/api.models';
import { SlaApi } from '../../core/api/sla.api';
import { toApiRequestError } from '../../core/http/api-request-error';
import { applyServerErrors, clearServerErrorOnChange } from '../../core/http/form-errors';
import { PRIORITIES, TICKET_TYPES, labelize } from '../../shared/labels';
import { formatDuration } from '../../shared/pipes';
import { IconComponent } from '../../shared/ui/icon';

const IMPORTS = [ReactiveFormsModule, MatDialogModule, MatButtonModule, MatFormFieldModule, MatInputModule, MatSelectModule, MatSlideToggleModule, MatCheckboxModule] as const;

export interface PolicyDialogData {
  policy?: SlaPolicy;
  calendars: BusinessCalendar[];
}

@Component({
  selector: 'od-sla-policy-dialog',
  imports: [...IMPORTS],
  template: `
    <h2 mat-dialog-title>{{ data.policy ? 'Edit SLA policy' : 'New SLA policy' }}</h2>
    <form [formGroup]="form" (ngSubmit)="submit()" novalidate>
      <mat-dialog-content>
        @if (error(); as message) {
          <p class="od-error-text" role="alert">{{ message }}</p>
        }
        <mat-form-field appearance="outline">
          <mat-label>Name</mat-label>
          <input matInput formControlName="name" maxlength="100" autocomplete="off" />
          <mat-error>{{ form.controls.name.getError('server') ?? 'Enter a name.' }}</mat-error>
        </mat-form-field>
        <div class="pair">
          <mat-form-field appearance="outline">
            <mat-label>Ticket type</mat-label>
            <mat-select formControlName="ticketType">
              @for (t of types; track t.value) {
                <mat-option [value]="t.value">{{ t.label }}</mat-option>
              }
            </mat-select>
          </mat-form-field>
          <mat-form-field appearance="outline">
            <mat-label>Priority</mat-label>
            <mat-select formControlName="priority">
              @for (p of priorities; track p) {
                <mat-option [value]="p">{{ label(p) }}</mat-option>
              }
            </mat-select>
            <mat-error>{{ form.controls.priority.getError('server') }}</mat-error>
          </mat-form-field>
        </div>
        <mat-form-field appearance="outline">
          <mat-label>Working hours</mat-label>
          <mat-select formControlName="businessCalendarId">
            <mat-option value="">Around the clock (24 × 7)</mat-option>
            @for (c of data.calendars; track c.id) {
              <mat-option [value]="c.id">{{ c.name }}</mat-option>
            }
          </mat-select>
          <mat-hint>The clock only runs inside these hours.</mat-hint>
        </mat-form-field>
        <div class="pair">
          <mat-form-field appearance="outline">
            <mat-label>First response within (minutes)</mat-label>
            <input matInput type="number" min="1" formControlName="firstResponseMinutes" />
            <mat-hint>{{ firstText() }}</mat-hint>
            <mat-error>{{ form.controls.firstResponseMinutes.getError('server') ?? 'Enter a whole number of minutes, at least 1.' }}</mat-error>
          </mat-form-field>
          <mat-form-field appearance="outline">
            <mat-label>Resolution within (minutes)</mat-label>
            <input matInput type="number" min="1" formControlName="resolutionMinutes" />
            <mat-hint>{{ resolutionText() }}</mat-hint>
            <mat-error>{{ form.controls.resolutionMinutes.getError('server') ?? 'Enter a whole number of minutes, at least 1.' }}</mat-error>
          </mat-form-field>
        </div>
        <mat-form-field appearance="outline">
          <mat-label>Warn at (% of the time used)</mat-label>
          <input matInput type="number" min="1" max="99" formControlName="escalationThresholdPercent" />
          <mat-hint>Past this point a ticket is "At risk" and the team is warned.</mat-hint>
          <mat-error>{{ form.controls.escalationThresholdPercent.getError('server') ?? 'Enter 1 to 99.' }}</mat-error>
        </mat-form-field>
        <mat-slide-toggle formControlName="active">Active (applies to new tickets)</mat-slide-toggle>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button type="button" mat-dialog-close>Cancel</button>
        <button mat-flat-button type="submit" [disabled]="busy()">{{ busy() ? 'Saving…' : 'Save policy' }}</button>
      </mat-dialog-actions>
    </form>
  `,
  styles: `mat-form-field { width: 100%; } .pair { display: grid; grid-template-columns: 1fr 1fr; gap: 12px; } @media (max-width: 560px) { .pair { grid-template-columns: 1fr; } }`,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class PolicyDialogComponent {
  protected readonly data = inject<PolicyDialogData>(MAT_DIALOG_DATA);
  private readonly ref = inject<MatDialogRef<PolicyDialogComponent, SlaPolicy>>(MatDialogRef);
  private readonly api = inject(SlaApi);
  protected readonly types = TICKET_TYPES;
  protected readonly priorities = PRIORITIES;
  protected readonly label = labelize;
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);

  protected readonly form = inject(NonNullableFormBuilder).group({
    name: [this.data.policy?.name ?? '', [Validators.required, Validators.maxLength(100)]],
    ticketType: [(this.data.policy?.ticketType ?? 'INCIDENT') as TicketType],
    priority: [(this.data.policy?.priority ?? 'MEDIUM') as Priority],
    businessCalendarId: [this.data.policy?.businessCalendarId ?? ''],
    firstResponseMinutes: [this.data.policy?.firstResponseMinutes ?? 60, [Validators.required, Validators.min(1)]],
    resolutionMinutes: [this.data.policy?.resolutionMinutes ?? 480, [Validators.required, Validators.min(1)]],
    escalationThresholdPercent: [this.data.policy?.escalationThresholdPercent ?? 80, [Validators.required, Validators.min(1), Validators.max(99)]],
    active: [this.data.policy?.active ?? true],
  });
  private readonly first = toSignal(this.form.controls.firstResponseMinutes.valueChanges.pipe(startWith(this.form.controls.firstResponseMinutes.value)), { requireSync: true });
  private readonly resolution = toSignal(this.form.controls.resolutionMinutes.valueChanges.pipe(startWith(this.form.controls.resolutionMinutes.value)), { requireSync: true });
  protected readonly firstText = computed(() => (this.first() > 0 ? `= ${formatDuration(this.first())}` : ''));
  protected readonly resolutionText = computed(() => (this.resolution() > 0 ? `= ${formatDuration(this.resolution())}` : ''));

  constructor() {
    clearServerErrorOnChange(this.form);
  }

  protected async submit(): Promise<void> {
    if (this.busy()) {
      return;
    }
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    const v = this.form.getRawValue();
    if (v.resolutionMinutes < v.firstResponseMinutes) {
      this.error.set('The resolution time cannot be shorter than the first response time.');
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    const request = {
      name: v.name.trim(),
      ticketType: v.ticketType,
      priority: v.priority,
      businessCalendarId: v.businessCalendarId || null,
      firstResponseMinutes: Number(v.firstResponseMinutes),
      resolutionMinutes: Number(v.resolutionMinutes),
      escalationThresholdPercent: Number(v.escalationThresholdPercent),
      active: v.active,
    };
    try {
      this.ref.close(await firstValueFrom(this.data.policy ? this.api.updatePolicy(this.data.policy.id, request) : this.api.createPolicy(request)));
    } catch (e) {
      const failure = toApiRequestError(e);
      if (!applyServerErrors(this.form, failure)) {
        this.error.set(failure.message);
      }
    } finally {
      this.busy.set(false);
    }
  }
}

export interface CalendarDialogData {
  calendar?: BusinessCalendar;
}

const WEEKDAYS = [
  { n: 1, label: 'Mon' }, { n: 2, label: 'Tue' }, { n: 3, label: 'Wed' }, { n: 4, label: 'Thu' }, { n: 5, label: 'Fri' }, { n: 6, label: 'Sat' }, { n: 7, label: 'Sun' },
];

function timeZones(): string[] {
  try {
    const zones = (Intl as unknown as { supportedValuesOf?: (key: string) => string[] }).supportedValuesOf?.('timeZone') ?? [];
    return zones.includes('UTC') ? zones : ['UTC', ...zones];
  } catch {
    return ['UTC'];
  }
}

@Component({
  selector: 'od-calendar-dialog',
  imports: [...IMPORTS, IconComponent],
  template: `
    <h2 mat-dialog-title>{{ data.calendar ? 'Edit working hours' : 'New working hours' }}</h2>
    <form [formGroup]="form" (ngSubmit)="submit()" novalidate>
      <mat-dialog-content>
        @if (error(); as message) {
          <p class="od-error-text" role="alert">{{ message }}</p>
        }
        <mat-form-field appearance="outline">
          <mat-label>Name</mat-label>
          <input matInput formControlName="name" maxlength="100" autocomplete="off" />
          <mat-error>{{ form.controls.name.getError('server') ?? 'Enter a name.' }}</mat-error>
        </mat-form-field>
        <mat-form-field appearance="outline">
          <mat-label>Time zone</mat-label>
          <input matInput formControlName="timezone" list="od-zones" autocomplete="off" />
          <datalist id="od-zones">
            @for (z of zones; track z) {
              <option [value]="z"></option>
            }
          </datalist>
          <mat-hint>For example Asia/Kolkata or Europe/Berlin. Daylight saving time is handled.</mat-hint>
          <mat-error>{{ form.controls.timezone.getError('server') ?? 'Use a valid time zone name.' }}</mat-error>
        </mat-form-field>
        <fieldset class="days">
          <legend>Working days</legend>
          @for (d of weekdays; track d.n) {
            <mat-checkbox [checked]="workDays().includes(d.n)" (change)="toggleDay(d.n, $event.checked)">{{ d.label }}</mat-checkbox>
          }
        </fieldset>
        <div class="pair">
          <mat-form-field appearance="outline">
            <mat-label>Start</mat-label>
            <input matInput type="time" formControlName="startTime" />
          </mat-form-field>
          <mat-form-field appearance="outline">
            <mat-label>End</mat-label>
            <input matInput type="time" formControlName="endTime" />
            <mat-error>{{ form.controls.endTime.getError('server') }}</mat-error>
          </mat-form-field>
        </div>

        <h3>Holidays (the clock stands still)</h3>
        <ul class="holidays" formArrayName="holidays">
          @for (h of holidays.controls; track h; let i = $index) {
            <li [formGroupName]="i">
              <input class="od-input" type="date" formControlName="date" [attr.aria-label]="'Holiday date ' + (i + 1)" />
              <input class="od-input name" formControlName="name" placeholder="Name" maxlength="100" [attr.aria-label]="'Holiday name ' + (i + 1)" />
              <button mat-icon-button type="button" (click)="removeHoliday(i)" [attr.aria-label]="'Remove holiday ' + (i + 1)"><od-icon name="close" /></button>
            </li>
          }
        </ul>
        <button mat-button type="button" (click)="addHoliday()"><od-icon name="add" [size]="18" /> Add holiday</button>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button type="button" mat-dialog-close>Cancel</button>
        <button mat-flat-button type="submit" [disabled]="busy()">{{ busy() ? 'Saving…' : 'Save' }}</button>
      </mat-dialog-actions>
    </form>
  `,
  styles: `
    mat-form-field { width: 100%; }
    .pair { display: grid; grid-template-columns: 1fr 1fr; gap: 12px; }
    .days { border: 1px solid var(--od-border); border-radius: 10px; padding: 4px 10px 8px; margin: 0 0 18px; display: flex; flex-wrap: wrap; column-gap: 4px; }
    legend { padding: 0 6px; font-size: 12.5px; color: var(--od-text-3); }
    h3 { margin: 4px 0 8px; font-size: 14px; }
    .holidays { list-style: none; margin: 0 0 6px; padding: 0; display: flex; flex-direction: column; gap: 8px; }
    .holidays li { display: flex; gap: 8px; align-items: center; }
    .name { flex: 1; min-width: 0; }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class CalendarDialogComponent {
  protected readonly data = inject<CalendarDialogData>(MAT_DIALOG_DATA);
  private readonly ref = inject<MatDialogRef<CalendarDialogComponent, BusinessCalendar>>(MatDialogRef);
  private readonly api = inject(SlaApi);
  private readonly fb = inject(NonNullableFormBuilder);
  protected readonly weekdays = WEEKDAYS;
  protected readonly zones = timeZones();
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly workDays = signal<number[]>(this.data.calendar?.workDays ?? [1, 2, 3, 4, 5]);

  protected readonly holidays: FormArray = this.fb.array(
    (this.data.calendar?.holidays ?? []).map((h) => this.fb.group({ date: [h.date, Validators.required], name: [h.name, Validators.required] })),
  );
  protected readonly form = this.fb.group({
    name: [this.data.calendar?.name ?? '', [Validators.required, Validators.maxLength(100)]],
    timezone: [this.data.calendar?.timezone ?? 'UTC', Validators.required],
    startTime: [this.data.calendar?.startTime ?? '09:00', Validators.required],
    endTime: [this.data.calendar?.endTime ?? '17:00', Validators.required],
    holidays: this.holidays,
  });

  constructor() {
    clearServerErrorOnChange(this.form);
  }

  protected toggleDay(day: number, checked: boolean): void {
    this.workDays.update((days) => (checked ? [...new Set([...days, day])].sort() : days.filter((d) => d !== day)));
  }

  protected addHoliday(): void {
    this.holidays.push(this.fb.group({ date: ['', Validators.required], name: ['', Validators.required] }));
  }

  protected removeHoliday(index: number): void {
    this.holidays.removeAt(index);
  }

  protected async submit(): Promise<void> {
    if (this.busy()) {
      return;
    }
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    if (this.workDays().length === 0) {
      this.error.set('Choose at least one working day.');
      return;
    }
    const v = this.form.getRawValue();
    if (v.endTime <= v.startTime) {
      this.error.set('The end of the working day must be after its start.');
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    const request = {
      name: v.name.trim(),
      timezone: v.timezone.trim(),
      workDays: this.workDays(),
      startTime: v.startTime,
      endTime: v.endTime,
      holidays: (v.holidays as Array<{ date: string; name: string }>).map((h) => ({ date: h.date, name: h.name.trim() })),
    };
    try {
      this.ref.close(await firstValueFrom(this.data.calendar ? this.api.updateCalendar(this.data.calendar.id, request) : this.api.createCalendar(request)));
    } catch (e) {
      const failure = toApiRequestError(e);
      if (!applyServerErrors(this.form, failure)) {
        this.error.set(failure.message);
      }
    } finally {
      this.busy.set(false);
    }
  }
}

