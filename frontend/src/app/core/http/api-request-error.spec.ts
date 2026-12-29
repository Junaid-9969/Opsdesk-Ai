import { HttpErrorResponse, HttpHeaders } from '@angular/common/http';
import { ApiRequestError, toApiRequestError } from './api-request-error';

function failure(status: number, error: unknown = null, headers: Record<string, string> = {}): HttpErrorResponse {
  return new HttpErrorResponse({ status, statusText: 'x', error, headers: new HttpHeaders(headers) });
}

describe('toApiRequestError', () => {
  it('reads the stable error body the backend sends', () => {
    const error = toApiRequestError(
      failure(422, {
        code: 'VALIDATION_FAILED',
        message: 'The request has invalid fields.',
        fieldErrors: [{ field: 'title', message: 'must not be blank' }],
        correlationId: 'c-123',
      }),
    );
    expect(error).toBeInstanceOf(ApiRequestError);
    expect(error.status).toBe(422);
    expect(error.code).toBe('VALIDATION_FAILED');
    expect(error.message).toBe('The request has invalid fields.');
    expect(error.correlationId).toBe('c-123');
    expect(error.fieldMessage('title')).toBe('must not be blank');
    expect(error.fieldMessage('description')).toBeNull();
  });

  it('falls back to the correlation id header', () => {
    expect(toApiRequestError(failure(500, null, { 'X-Correlation-Id': 'abc' })).correlationId).toBe('abc');
  });

  it('describes an unreachable server', () => {
    const error = toApiRequestError(failure(0));
    expect(error.isNetwork).toBe(true);
    expect(error.code).toBe('NETWORK');
    expect(error.message).toMatch(/cannot be reached/i);
  });

  it('uses a readable default message when the body has none', () => {
    expect(toApiRequestError(failure(401)).message).toBe('Please sign in again.');
    expect(toApiRequestError(failure(403)).message).toBe('You do not have permission to do that.');
    expect(toApiRequestError(failure(404)).message).toMatch(/could not be found/);
    expect(toApiRequestError(failure(429)).message).toMatch(/too many requests/i);
    expect(toApiRequestError(failure(503)).message).toMatch(/server had a problem/i);
    expect(toApiRequestError(failure(400, '<html>proxy page</html>')).message).toBe('The request could not be completed.');
  });

  it('never shows a non-JSON body to the user', () => {
    const error = toApiRequestError(failure(502, '<html>bad gateway</html>'));
    expect(error.code).toBe('UNKNOWN');
    expect(error.message).not.toContain('<html>');
  });

  it('reads Retry-After only when it is a positive number', () => {
    expect(toApiRequestError(failure(429, null, { 'Retry-After': '120' })).retryAfterSeconds).toBe(120);
    expect(toApiRequestError(failure(429, null, { 'Retry-After': 'tomorrow' })).retryAfterSeconds).toBeNull();
    expect(toApiRequestError(failure(429, null, { 'Retry-After': '0' })).retryAfterSeconds).toBeNull();
    expect(toApiRequestError(failure(429)).retryAfterSeconds).toBeNull();
  });

  it('returns an ApiRequestError unchanged', () => {
    const original = new ApiRequestError(409, 'CONFLICT', 'Changed by someone else.');
    expect(toApiRequestError(original)).toBe(original);
  });

  it('wraps anything else with a generic message', () => {
    const error = toApiRequestError(new TypeError('boom'));
    expect(error.status).toBe(-1);
    expect(error.message).toBe('Something went wrong. Please try again.');
    expect(error.message).not.toContain('boom');
  });
});
