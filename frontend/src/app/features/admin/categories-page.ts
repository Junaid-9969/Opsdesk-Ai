import { ChangeDetectionStrategy, Component, OnInit, inject, signal } from '@angular/core';
import { NonNullableFormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { MatButtonModule } from '@angular/material/button';
import { MAT_DIALOG_DATA, MatDialog, MatDialogModule, MatDialogRef } from '@angular/material/dialog';
import { MatFormFieldModule } from '@angular/material/form-field';
import { MatInputModule } from '@angular/material/input';
import { MatSelectModule } from '@angular/material/select';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { firstValueFrom } from 'rxjs';
import { Category, TeamRef, TicketType } from '../../core/api/api.models';
import { AdminApi } from '../../core/api/admin.api';
import { ReferenceApi } from '../../core/api/reference.api';
import { toApiRequestError } from '../../core/http/api-request-error';
import { applyServerErrors, clearServerErrorOnChange } from '../../core/http/form-errors';
import { ToastService } from '../../core/ui/toast.service';
import { loadedOnce } from '../../core/util/loaded';
import { IconComponent } from '../../shared/ui/icon';
import { PageHeaderComponent } from '../../shared/ui/page-header';
import { EmptyStateComponent, ErrorStateComponent, LoadingComponent } from '../../shared/ui/states';

interface CategoryDialogData {
  category?: Category;
}

@Component({
  selector: 'od-category-dialog',
  imports: [ReactiveFormsModule, MatDialogModule, MatButtonModule, MatFormFieldModule, MatInputModule, MatSelectModule, MatSlideToggleModule],
  template: `
    <h2 mat-dialog-title>{{ data.category ? 'Edit category' : 'New category' }}</h2>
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
          <mat-label>Description (optional)</mat-label>
          <input matInput formControlName="description" maxlength="300" autocomplete="off" />
        </mat-form-field>
        <mat-form-field appearance="outline">
          <mat-label>Applies to</mat-label>
          <mat-select formControlName="ticketType">
            <mat-option value="">Incidents and service requests</mat-option>
            <mat-option value="INCIDENT">Incidents only</mat-option>
            <mat-option value="SERVICE_REQUEST">Service requests only</mat-option>
          </mat-select>
        </mat-form-field>
        <mat-form-field appearance="outline">
          <mat-label>Default team</mat-label>
          <mat-select formControlName="defaultTeamId">
            <mat-option value="">None (tickets start unrouted)</mat-option>
            @for (t of teams(); track t.id) {
              <mat-option [value]="t.id">{{ t.name }}</mat-option>
            }
          </mat-select>
          <mat-hint>New tickets of this category go to this team's queue.</mat-hint>
        </mat-form-field>
        <mat-slide-toggle formControlName="active">Active (can be chosen on new tickets)</mat-slide-toggle>
      </mat-dialog-content>
      <mat-dialog-actions align="end">
        <button mat-button type="button" mat-dialog-close>Cancel</button>
        <button mat-flat-button type="submit" [disabled]="busy()">{{ busy() ? 'Saving…' : 'Save' }}</button>
      </mat-dialog-actions>
    </form>
  `,
  styles: `mat-form-field { width: 100%; }`,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class CategoryDialogComponent implements OnInit {
  protected readonly data = inject<CategoryDialogData>(MAT_DIALOG_DATA);
  private readonly ref = inject<MatDialogRef<CategoryDialogComponent, Category>>(MatDialogRef);
  private readonly api = inject(AdminApi);
  private readonly reference = inject(ReferenceApi);
  protected readonly teams = signal<TeamRef[]>([]);
  protected readonly busy = signal(false);
  protected readonly error = signal<string | null>(null);
  protected readonly form = inject(NonNullableFormBuilder).group({
    name: [this.data.category?.name ?? '', [Validators.required, Validators.maxLength(100)]],
    description: [this.data.category?.description ?? ''],
    ticketType: [(this.data.category?.ticketType ?? '') as TicketType | ''],
    defaultTeamId: [this.data.category?.defaultTeam?.id ?? ''],
    active: [this.data.category?.active ?? true],
  });

  constructor() {
    clearServerErrorOnChange(this.form);
  }

  ngOnInit(): void {
    this.reference.teamDirectory().subscribe({ next: (t) => this.teams.set(t), error: () => this.teams.set([]) });
  }

  protected async submit(): Promise<void> {
    if (this.busy()) {
      return;
    }
    if (this.form.invalid) {
      this.form.markAllAsTouched();
      return;
    }
    this.busy.set(true);
    this.error.set(null);
    const v = this.form.getRawValue();
    const request = {
      name: v.name.trim(),
      description: v.description.trim() || null,
      ticketType: v.ticketType || null,
      defaultTeamId: v.defaultTeamId || null,
      active: v.active,
    };
    try {
      this.ref.close(await firstValueFrom(this.data.category ? this.api.updateCategory(this.data.category.id, request) : this.api.createCategory(request)));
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

@Component({
  selector: 'od-categories-page',
  imports: [MatButtonModule, PageHeaderComponent, EmptyStateComponent, ErrorStateComponent, LoadingComponent, IconComponent],
  template: `
    <div class="od-page od-stack">
      <od-page-header title="Categories" subtitle="What a ticket is about. A category can route new tickets to a default team.">
        <button mat-flat-button type="button" (click)="create()"><od-icon name="add" [size]="18" /> New category</button>
      </od-page-header>

      @if (view.loading()) {
        <od-loading [count]="5" [height]="44" />
      } @else if (view.error(); as err) {
        <od-error-state [message]="err.message" (retry)="view.reload()" />
      } @else if (view.data(); as list) {
        @if (list.length === 0) {
          <div class="od-card"><od-empty icon="category" title="No categories yet" message="Create the first one so people can classify their tickets." /></div>
        } @else {
          <div class="od-table-wrap">
            <table class="od-table">
              <caption class="sr-only">Categories</caption>
              <thead><tr><th scope="col">Name</th><th scope="col">Applies to</th><th scope="col">Default team</th><th scope="col">Status</th><th scope="col"><span class="sr-only">Actions</span></th></tr></thead>
              <tbody>
                @for (c of list; track c.id) {
                  <tr>
                    <td><div class="name">{{ c.name }}</div><div class="od-muted od-small">{{ c.description }}</div></td>
                    <td>{{ c.ticketType === 'INCIDENT' ? 'Incidents' : c.ticketType === 'SERVICE_REQUEST' ? 'Service requests' : 'Both' }}</td>
                    <td>{{ c.defaultTeam?.name ?? '–' }}</td>
                    <td><span class="od-badge" [class.od-badge--success]="c.active">{{ c.active ? 'Active' : 'Inactive' }}</span></td>
                    <td class="actions"><button mat-button type="button" (click)="edit(c)" [attr.aria-label]="'Edit ' + c.name">Edit</button></td>
                  </tr>
                }
              </tbody>
            </table>
          </div>
        }
      }
    </div>
  `,
  styles: `.name { font-weight: 600; } .actions { text-align: right; }`,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class CategoriesPageComponent {
  private readonly api = inject(AdminApi);
  private readonly dialog = inject(MatDialog);
  private readonly toast = inject(ToastService);
  protected readonly view = loadedOnce(() => this.api.categories());

  protected async create(): Promise<void> {
    const saved = await firstValueFrom(this.dialog.open(CategoryDialogComponent, { data: {}, width: '500px', maxWidth: '94vw' }).afterClosed());
    if (saved) {
      this.toast.success('Category created');
      this.view.reload();
    }
  }

  protected async edit(category: Category): Promise<void> {
    const saved = await firstValueFrom(this.dialog.open(CategoryDialogComponent, { data: { category }, width: '500px', maxWidth: '94vw' }).afterClosed());
    if (saved) {
      this.toast.success('Category saved');
      this.view.reload();
    }
  }
}
