import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import {
  KbArticleDetail,
  KbArticleRevision,
  KbArticleSummary,
  KbArticleUpsertRequest,
  KbFeedbackResult,
  KbSearchParams,
  Page,
  Uuid,
} from './api.models';
import { API_BASE, toParams } from './http';

@Injectable({ providedIn: 'root' })
export class KbApi {
  private readonly http = inject(HttpClient);
  private readonly base = `${API_BASE}/kb/articles`;

  search(params: KbSearchParams): Observable<Page<KbArticleSummary>> {
    return this.http.get<Page<KbArticleSummary>>(this.base, { params: toParams(params) });
  }

  get(id: Uuid): Observable<KbArticleDetail> {
    return this.http.get<KbArticleDetail>(`${this.base}/${id}`);
  }

  create(request: KbArticleUpsertRequest): Observable<KbArticleDetail> {
    return this.http.post<KbArticleDetail>(this.base, request);
  }

  update(id: Uuid, request: KbArticleUpsertRequest): Observable<KbArticleDetail> {
    return this.http.put<KbArticleDetail>(`${this.base}/${id}`, request);
  }

  publish(id: Uuid): Observable<KbArticleDetail> {
    return this.http.post<KbArticleDetail>(`${this.base}/${id}/publish`, {});
  }

  unpublish(id: Uuid): Observable<KbArticleDetail> {
    return this.http.post<KbArticleDetail>(`${this.base}/${id}/unpublish`, {});
  }

  archive(id: Uuid): Observable<KbArticleDetail> {
    return this.http.post<KbArticleDetail>(`${this.base}/${id}/archive`, {});
  }

  remove(id: Uuid): Observable<void> {
    return this.http.delete<void>(`${this.base}/${id}`);
  }

  revisions(id: Uuid): Observable<KbArticleRevision[]> {
    return this.http.get<KbArticleRevision[]>(`${this.base}/${id}/revisions`);
  }

  feedback(id: Uuid, helpful: boolean): Observable<KbFeedbackResult> {
    return this.http.put<KbFeedbackResult>(`${this.base}/${id}/feedback`, { helpful });
  }
}
