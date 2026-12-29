import { TestBed } from '@angular/core/testing';
import { ThemeService } from './theme.service';

const KEY = 'opsdesk.theme';

function mockSystemTheme(dark: boolean): { change: (dark: boolean) => void } {
  const listeners: ((event: { matches: boolean }) => void)[] = [];
  vi.stubGlobal('matchMedia', (query: string) => ({
    media: query,
    matches: dark,
    addEventListener: (_type: string, listener: (event: { matches: boolean }) => void) => listeners.push(listener),
    removeEventListener: () => undefined,
  }));
  return { change: (value) => listeners.forEach((listener) => listener({ matches: value })) };
}

describe('ThemeService', () => {
  const root = document.documentElement;

  beforeEach(() => {
    localStorage.clear();
    root.removeAttribute('data-theme');
  });

  afterEach(() => {
    vi.restoreAllMocks();
    vi.unstubAllGlobals();
    localStorage.clear();
    root.removeAttribute('data-theme');
  });

  it('follows the system when nothing is stored and sets no attribute', () => {
    const theme = TestBed.inject(ThemeService);
    expect(theme.preference()).toBe('system');
    expect(root.hasAttribute('data-theme')).toBe(false);
    expect(theme.effective()).toBe('light');
  });

  it('applies and stores an explicit choice', () => {
    const theme = TestBed.inject(ThemeService);
    theme.set('dark');
    expect(root.getAttribute('data-theme')).toBe('dark');
    expect(localStorage.getItem(KEY)).toBe('dark');
    expect(theme.effective()).toBe('dark');

    theme.set('light');
    expect(root.getAttribute('data-theme')).toBe('light');
    expect(localStorage.getItem(KEY)).toBe('light');
    expect(theme.effective()).toBe('light');
  });

  it('going back to "system" removes the attribute and the stored value', () => {
    const theme = TestBed.inject(ThemeService);
    theme.set('dark');
    theme.set('system');
    expect(root.hasAttribute('data-theme')).toBe(false);
    expect(localStorage.getItem(KEY)).toBeNull();
    expect(theme.preference()).toBe('system');
  });

  it('restores the stored choice when it starts', () => {
    localStorage.setItem(KEY, 'dark');
    const theme = TestBed.inject(ThemeService);
    expect(theme.preference()).toBe('dark');
    expect(root.getAttribute('data-theme')).toBe('dark');
  });

  it('ignores a stored value it does not know', () => {
    localStorage.setItem(KEY, 'neon');
    const theme = TestBed.inject(ThemeService);
    expect(theme.preference()).toBe('system');
    expect(root.hasAttribute('data-theme')).toBe(false);
  });

  it('tracks the operating system while the choice is "system"', () => {
    const system = mockSystemTheme(true);
    const theme = TestBed.inject(ThemeService);
    expect(theme.effective()).toBe('dark');
    system.change(false);
    expect(theme.effective()).toBe('light');
    system.change(true);
    expect(theme.effective()).toBe('dark');
  });

  it('an explicit choice wins over the operating system', () => {
    mockSystemTheme(true);
    const theme = TestBed.inject(ThemeService);
    theme.set('light');
    expect(theme.effective()).toBe('light');
  });

  it('still switches when browser storage is blocked', () => {
    vi.spyOn(Storage.prototype, 'setItem').mockImplementation(() => {
      throw new DOMException('blocked', 'SecurityError');
    });
    const theme = TestBed.inject(ThemeService);
    expect(() => theme.set('dark')).not.toThrow();
    expect(root.getAttribute('data-theme')).toBe('dark');
    expect(theme.effective()).toBe('dark');
  });

  it('starts in "system" when browser storage cannot be read', () => {
    vi.spyOn(Storage.prototype, 'getItem').mockImplementation(() => {
      throw new DOMException('blocked', 'SecurityError');
    });
    expect(TestBed.inject(ThemeService).preference()).toBe('system');
  });
});
