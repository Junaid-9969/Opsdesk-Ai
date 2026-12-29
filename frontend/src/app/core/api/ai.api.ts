import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { AiKbRecommendationRequest, AiKbRecommendations, AiStatus } from './api.models';
import { API_BASE } from './http';

/** AI-related calls the pages use. Everything that needs a language model reports 503 AI_UNAVAILABLE until one is connected. */
@Injectable({ providedIn: 'root' })
export class AiApi {
  private readonly http = inject(HttpClient);

  status(): Observable<AiStatus> {
    return this.http.get<AiStatus>(`${API_BASE}/ai/status`);
  }

  kbRecommendations(request: AiKbRecommendationRequest): Observable<AiKbRecommendations> {
    return this.http.post<AiKbRecommendations>(`${API_BASE}/ai/kb-recommendations`, request);
  }
}
