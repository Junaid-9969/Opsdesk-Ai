import { safeReturnUrl } from './return-url';

describe('safeReturnUrl', () => {
  it('accepts in-app paths with query strings and fragments', () => {
    expect(safeReturnUrl('/tickets')).toBe('/tickets');
    expect(safeReturnUrl('/tickets?status=NEW&page=2')).toBe('/tickets?status=NEW&page=2');
    expect(safeReturnUrl('/kb/123#top')).toBe('/kb/123#top');
  });

  it('rejects anything that could leave the site', () => {
    for (const value of ['https://evil.test', 'http://evil.test/x', '//evil.test', '///evil.test', '/\\evil.test', 'javascript:alert(1)', '/javascript:alert(1)', 'evil.test', '']) {
      expect(safeReturnUrl(value)).toBeNull();
    }
  });

  it('rejects control characters and oversized values', () => {
    expect(safeReturnUrl('/tickets\nSet-Cookie: x')).toBeNull();
    expect(safeReturnUrl('/' + 'a'.repeat(2500))).toBeNull();
  });

  it('never sends the user back to the sign-in page', () => {
    expect(safeReturnUrl('/login?returnUrl=/tickets')).toBeNull();
  });

  it('handles missing values', () => {
    expect(safeReturnUrl(null)).toBeNull();
    expect(safeReturnUrl(undefined)).toBeNull();
  });
});
