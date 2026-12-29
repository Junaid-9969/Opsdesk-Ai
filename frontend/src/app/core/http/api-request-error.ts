import { HttpErrorResponse } from '@angular/common/http';
import { ApiError, FieldError } from '../api/api.models';

/** A failed API call in a form the UI can show: stable code, safe message, per-field messages. */
export class ApiRequestError extends Error {
  constructor(
    readonly status: number,
    readonly code: string,
    message: string,
    readonly fieldErrors: FieldError[] = [],
    readonly correlationId: string | null = null,
    readonly retryAfterSeconds: number | null = null,
  ) {
    super(message);
    this.name = 'ApiRequestError';
  }

  /** The message for one form field, if the server reported one. */
  fieldMessage(field: string): string | null {
    return this.fieldErrors.find((e) => e.field === field)?.message ?? null;
  }

  get isNetwork(): boolean {
    return this.status === 0;
  }
}

/** Converts whatever an HttpClient call rejected with into an ApiRequestError. */
export function toApiRequestError(error: unknown): ApiRequestError {
  if (error instanceof ApiRequestError) {
    return error;
  }
  if (error instanceof HttpErrorResponse) {
    if (error.status === 0) {
      return new ApiRequestError(0, 'NETWORK', 'The server cannot be reached. Check your connection and try again.');
    }
    const body = (typeof error.error === 'object' && error.error !== null ? error.error : {}) as Partial<ApiError>;
    const retry = Number(error.headers?.get('Retry-After'));
    return new ApiRequestError(
      error.status,
      body.code ?? 'UNKNOWN',
      body.message ?? defaultMessage(error.status),
      body.fieldErrors ?? [],
      body.correlationId ?? error.headers?.get('X-Correlation-Id') ?? null,
      Number.isFinite(retry) && retry > 0 ? retry : null,
    );
  }
  return new ApiRequestError(-1, 'UNKNOWN', 'Something went wrong. Please try again.');
}

function defaultMessage(status: number): string {
  switch (status) {
    case 401:
      return 'Please sign in again.';
    case 403:
      return 'You do not have permission to do that.';
    case 404:
      return 'This could not be found, or you do not have access to it.';
    case 429:
      return 'Too many requests. Please wait a moment and try again.';
    default:
      return status >= 500 ? 'The server had a problem. Please try again shortly.' : 'The request could not be completed.';
  }
}
