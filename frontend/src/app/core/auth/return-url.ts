/**
 * Accepts a return URL only if it is an in-app path. Anything that could leave the site (absolute URLs, protocol-relative
 * "//host", backslash tricks, control characters) is dropped, so the sign-in page cannot be used as an open redirect.
 */
export function safeReturnUrl(value: string | null | undefined): string | null {
  if (!value || value.length > 2000) {
    return null;
  }
  if (!value.startsWith('/') || value.startsWith('//') || value.includes('\\')) {
    return null;
  }
  // eslint-disable-next-line no-control-regex
  if (/[\u0000-\u001f\u007f]/.test(value) || /^\/+[a-z][a-z0-9+.-]*:/i.test(value)) {
    return null;
  }
  if (value.startsWith('/login')) {
    return null;
  }
  return value;
}
