import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import { AiKbRecommendationRequest, AiKbRecommendations, AiStatus, AiText, Uuid } from './api.models';
import { API_BASE } from './http';

/** AI-related calls the pages use. Calls that need a language model report 503 AI_UNAVAILABLE until one is connected. */
@Injectable({ providedIn: 'root' })
export class AiApi {
  private readonly http = inject(HttpClient);

  status(): Observable<AiStatus> {
    return this.http.get<AiStatus>(`${API_BASE}/ai/status`);
  }

  kbRecommendations(request: AiKbRecommendationRequest): Observable<AiKbRecommendations> {
    return this.http.post<AiKbRecommendations>(`${API_BASE}/ai/kb-recommendations`, request);
  }

  summarizeTicket(ticketId: Uuid): Observable<AiText> {
    return this.http.post<AiText>(`${API_BASE}/ai/tickets/${ticketId}/summary`, {});
  }

  suggestReply(ticketId: Uuid): Observable<AiText> {
    return this.http.post<AiText>(`${API_BASE}/ai/tickets/${ticketId}/suggest-reply`, {});
  }
}
