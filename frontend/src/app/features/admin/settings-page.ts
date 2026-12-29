import { ChangeDetectionStrategy, Component, computed, inject, signal } from '@angular/core';
import { MatButtonModule } from '@angular/material/button';
import { MatSlideToggleModule } from '@angular/material/slide-toggle';
import { firstValueFrom } from 'rxjs';
import { AppSetting } from '../../core/api/api.models';
import { AdminApi } from '../../core/api/admin.api';
import { toApiRequestError } from '../../core/http/api-request-error';
import { ToastService } from '../../core/ui/toast.service';
import { loadedOnce } from '../../core/util/loaded';
import { labelize } from '../../shared/labels';
import { PageHeaderComponent } from '../../shared/ui/page-header';
import { ErrorStateComponent, LoadingComponent } from '../../shared/ui/states';

@Component({
  selector: 'od-settings-page',
  imports: [MatButtonModule, MatSlideToggleModule, PageHeaderComponent, ErrorStateComponent, LoadingComponent],
  template: `
    <div class="od-page od-stack">
      <od-page-header title="Settings" subtitle="Workflow rules and general options. Every change is recorded in the audit log." />

      @if (view.loading()) {
        <od-loading [count]="4" [height]="64" />
      } @else if (view.error(); as err) {
        <od-error-state [message]="err.message" (retry)="view.reload()" />
      } @else {
        @for (group of groups(); track group.name) {
          <section class="od-card" [attr.aria-labelledby]="'g-' + group.name">
            <h2 [id]="'g-' + group.name">{{ group.title }}</h2>
            <ul class="rows">
              @for (s of group.items; track s.key) {
                <li>
                  <div class="text">
                    <label [for]="'s-' + s.key" class="title">{{ label(s.key) }}</label>
                    <div class="od-muted od-small">{{ s.description }}</div>
                    @if (errors()[s.key]; as message) {
                      <div class="od-error-text" role="alert">{{ message }}</div>
                    }
                  </div>
                  <div class="control">
                    @if (s.type === 'BOOLEAN') {
                      <mat-slide-toggle [id]="'s-' + s.key" [checked]="value(s) === 'true'" (change)="set(s, $event.checked ? 'true' : 'false')">{{ value(s) === 'true' ? 'On' : 'Off' }}</mat-slide-toggle>
                    } @else if (s.type === 'INTEGER') {
                      <input class="od-input num" type="number" [id]="'s-' + s.key" [value]="value(s)" (input)="set(s, $any($event.target).value)" />
                    } @else {
                      <input class="od-input" type="text" [id]="'s-' + s.key" [value]="value(s)" (input)="set(s, $any($event.target).value)" />
                    }
                    <button mat-flat-button type="button" [disabled]="!changed(s) || saving() === s.key" (click)="save(s)">{{ saving() === s.key ? 'Saving…' : 'Save' }}</button>
                  </div>
                </li>
              }
            </ul>
          </section>
        }
      }
    </div>
  `,
  styles: `
    .rows { list-style: none; margin: 0; padding: 0; }
    li { display: flex; flex-wrap: wrap; gap: 12px 24px; justify-content: space-between; align-items: center; padding: 14px 0; border-top: 1px solid var(--od-border); }
    li:first-child { border-top: 0; padding-top: 4px; }
    .text { flex: 1 1 320px; min-width: 0; }
    .title { font-weight: 600; display: block; }
    .control { display: flex; gap: 10px; align-items: center; }
    .num { width: 110px; }
  `,
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class SettingsPageComponent {
  private readonly api = inject(AdminApi);
  private readonly toast = inject(ToastService);
  protected readonly view = loadedOnce(() => this.api.settings());
  private readonly drafts = signal<Record<string, string>>({});
  protected readonly saving = signal<string | null>(null);
  protected readonly errors = signal<Record<string, string>>({});
  protected readonly label = (key: string): string => labelize(key.replaceAll('.', '_').replaceAll('-', '_'));

  protected readonly groups = computed(() => {
    const items = this.view.data() ?? [];
    const named: Array<{ name: string; title: string; items: AppSetting[] }> = [
      { name: 'WORKFLOW', title: 'Ticket workflow', items: items.filter((s) => s.group === 'WORKFLOW') },
      { name: 'GENERAL', title: 'General', items: items.filter((s) => s.group === 'GENERAL') },
    ];
    return named.filter((g) => g.items.length > 0);
  });

  protected value(setting: AppSetting): string {
    return this.drafts()[setting.key] ?? setting.value;
  }

  protected changed(setting: AppSetting): boolean {
    return this.value(setting) !== setting.value;
  }

  protected set(setting: AppSetting, value: string): void {
    this.drafts.update((d) => ({ ...d, [setting.key]: value }));
    this.errors.update(({ [setting.key]: _cleared, ...rest }) => rest);
  }

  protected async save(setting: AppSetting): Promise<void> {
    this.saving.set(setting.key);
    try {
      await firstValueFrom(this.api.updateSetting(setting.key, this.value(setting).trim()));
      this.drafts.update(({ [setting.key]: _saved, ...rest }) => rest);
      this.toast.success('Setting saved');
      this.view.reload();
    } catch (e) {
      const failure = toApiRequestError(e);
      this.errors.update((all) => ({ ...all, [setting.key]: failure.fieldMessage('value') ?? failure.message }));
    } finally {
      this.saving.set(null);
    }
  }
}
