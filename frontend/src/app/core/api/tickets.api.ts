import { HttpClient, HttpHeaders } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { Observable } from 'rxjs';
import {
  AssignRequest,
  CreateCommentRequest,
  CreateTicketRequest,
  LinkTicketRequest,
  Page,
  TicketComment,
  TicketDetail,
  TicketEvent,
  TicketSearchParams,
  TicketSummary,
  TransitionRequest,
  UpdateTicketRequest,
  Uuid,
} from './api.models';
import { API_BASE, toParams } from './http';

@Injectable({ providedIn: 'root' })
export class TicketsApi {
  private readonly http = inject(HttpClient);
  private readonly base = `${API_BASE}/tickets`;

  search(params: TicketSearchParams): Observable<Page<TicketSummary>> {
    return this.http.get<Page<TicketSummary>>(this.base, { params: toParams(params) });
  }

  get(id: Uuid): Observable<TicketDetail> {
    return this.http.get<TicketDetail>(`${this.base}/${id}`);
  }

  /** The key makes a retry after a lost response return the first ticket instead of creating a second one. */
  create(request: CreateTicketRequest, idempotencyKey: string): Observable<TicketDetail> {
    return this.http.post<TicketDetail>(this.base, request, { headers: new HttpHeaders({ 'Idempotency-Key': idempotencyKey }) });
  }

  update(id: Uuid, request: UpdateTicketRequest): Observable<TicketDetail> {
    return this.http.patch<TicketDetail>(`${this.base}/${id}`, request);
  }

  transition(id: Uuid, request: TransitionRequest): Observable<TicketDetail> {
    return this.http.post<TicketDetail>(`${this.base}/${id}/transitions`, request);
  }

  assign(id: Uuid, request: AssignRequest): Observable<TicketDetail> {
    return this.http.post<TicketDetail>(`${this.base}/${id}/assignment`, request);
  }

  accept(id: Uuid): Observable<TicketDetail> {
    return this.http.post<TicketDetail>(`${this.base}/${id}/accept`, {});
  }

  comments(id: Uuid): Observable<TicketComment[]> {
    return this.http.get<TicketComment[]>(`${this.base}/${id}/comments`);
  }

  addComment(id: Uuid, request: CreateCommentRequest, idempotencyKey: string): Observable<TicketComment> {
    return this.http.post<TicketComment>(`${this.base}/${id}/comments`, request, {
      headers: new HttpHeaders({ 'Idempotency-Key': idempotencyKey }),
    });
  }

  events(id: Uuid): Observable<TicketEvent[]> {
    return this.http.get<TicketEvent[]>(`${this.base}/${id}/events`);
  }

  link(id: Uuid, request: LinkTicketRequest): Observable<TicketDetail> {
    return this.http.post<TicketDetail>(`${this.base}/${id}/links`, request);
  }

  unlink(id: Uuid, relatedTicketId: Uuid): Observable<void> {
    return this.http.delete<void>(`${this.base}/${id}/links/${relatedTicketId}`);
  }
}
