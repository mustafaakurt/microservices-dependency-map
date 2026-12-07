import type { ApiError } from './types';

/** API hata gövdesini taşır; arayüz `code`, `message`, `hint` alanlarını gösterir. */
export class ApiRequestError extends Error {
  readonly apiError: ApiError;

  constructor(apiError: ApiError) {
    super(apiError.message);
    this.name = 'ApiRequestError';
    this.apiError = apiError;
  }
}

/** Sorgu hatasını her zaman sözleşmedeki biçime çevirir; bileşenler tek tipte hata görür. */
export function toApiError(error: unknown): ApiError {
  if (error instanceof ApiRequestError) return error.apiError;
  return {
    status: 0,
    code: 'UNKNOWN_ERROR',
    message: error instanceof Error ? error.message : 'Bilinmeyen hata',
    hint: '',
  };
}
