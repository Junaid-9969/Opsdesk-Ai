import { Component, signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { SelectValueDirective } from './select-value';

@Component({
  selector: 'od-select-host',
  imports: [SelectValueDirective],
  template: `
    <select id="period" [value]="days()" (change)="days.set(+$any($event.target).value)">
      @for (option of options(); track option) {
        <option [value]="option">Last {{ option }} days</option>
      }
    </select>
    <select id="team" [value]="team()">
      <option value="">Any team</option>
      @for (t of teams(); track t) {
        <option [value]="t">{{ t }}</option>
      }
    </select>
  `,
})
class SelectHost {
  readonly options = signal([7, 30, 90]);
  readonly days = signal(30);
  readonly teams = signal<string[]>([]);
  readonly team = signal('net');
}

describe('SelectValueDirective', () => {
  const setup = () => {
    const fixture = TestBed.createComponent(SelectHost);
    fixture.detectChanges();
    const root = fixture.nativeElement as HTMLElement;
    return { fixture, host: fixture.componentInstance, period: root.querySelector<HTMLSelectElement>('#period')!, team: root.querySelector<HTMLSelectElement>('#team')! };
  };

  it('selects the bound option even though @for creates the options after the binding runs', () => {
    const { period } = setup();
    expect(period.value).toBe('30');
    expect(period.selectedOptions[0]?.textContent?.trim()).toBe('Last 30 days');
  });

  it('applies the value once options that arrive later exist', () => {
    const { fixture, host, team } = setup();
    expect(team.value).toBe('');
    host.teams.set(['sd', 'net', 'app']);
    fixture.detectChanges();
    expect(team.value).toBe('net');
  });

  it('follows changes of the bound value', () => {
    const { fixture, host, period } = setup();
    host.days.set(90);
    fixture.detectChanges();
    expect(period.value).toBe('90');
  });

  it('puts a select back when the state did not accept the user change', () => {
    const { fixture, host, period } = setup();
    host.options.set([7, 30, 90]);
    period.value = '7';
    fixture.detectChanges();
    expect(period.value).toBe('30');
  });

  it('a plain [value] binding does not manage this (documents why the directive exists)', () => {
    @Component({ selector: 'od-plain-host', template: `<select [value]="'30'">@for (o of [7, 30, 90]; track o) {<option [value]="o">{{ o }}</option>}</select>` })
    class PlainHost {}
    const fixture = TestBed.createComponent(PlainHost);
    fixture.detectChanges();
    const select = (fixture.nativeElement as HTMLElement).querySelector('select')!;
    expect(select.value).toBe('7');
  });
});
