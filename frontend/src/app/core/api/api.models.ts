/**
 * API contract between the Angular frontend and the Spring Boot backend.
 *
 * Every interface here mirrors a backend DTO record (package com.opsdesk.*.dto).
 * The human-readable endpoint catalogue lives in docs/api-overview.md.
 *
 * Conventions
 *  - Base path is /api/v1 (see environment.apiBaseUrl).
 *  - Timestamps are ISO-8601 instants in UTC ("2026-10-29T08:10:00Z"). Convert to the
 *    viewer's timezone only when rendering.
 *  - Dates are "YYYY-MM-DD". Identifiers are UUID strings.
 *  - Enums travel as UPPER_SNAKE_CASE strings.
 */

// ---------------------------------------------------------------------------
// Primitives
// ---------------------------------------------------------------------------
export type Uuid = string;
export type IsoInstant = string;
export type IsoDate = string;

export interface Page<T> {
  content: T[];
  /** Zero-based page index. */
  page: number;
  size: number;
  totalElements: number;
  totalPages: number;
}

export interface FieldError {
  field: string;
  message: string;
}

/** Every non-2xx response from the backend has this body. */
export interface ApiError {
  timestamp: IsoInstant;
  status: number;
  error: string;
  /** Stable machine-readable code, see ApiErrorCode. */
  code: ApiErrorCode | string;
  /** Safe, user-presentable message. Never contains stack traces. */
  message: string;
  path: string;
  correlationId: string | null;
  fieldErrors?: FieldError[];
}

export type ApiErrorCode =
  | 'VALIDATION_FAILED' // 400
  | 'MALFORMED_REQUEST' // 400
  | 'AUTHENTICATION_REQUIRED' // 401
  | 'INVALID_CREDENTIALS' // 401 (also used for disabled accounts: no enumeration)
  | 'ACCESS_DENIED' // 403
  | 'CSRF_TOKEN_INVALID' // 403
  | 'PASSWORD_CHANGE_REQUIRED' // 403 (temporary password: only /auth/** and /meta/config are allowed until changed)
  | 'NOT_FOUND' // 404 (also returned for resources the caller may not see)
  | 'METHOD_NOT_ALLOWED' // 405
  | 'CONFLICT' // 409
  | 'INVALID_STATE_TRANSITION' // 409
  | 'PAYLOAD_TOO_LARGE' // 413
  | 'UNSUPPORTED_MEDIA_TYPE' // 415
  | 'BUSINESS_RULE_VIOLATION' // 422
  | 'RATE_LIMITED' // 429 (+ Retry-After header, seconds)
  | 'AI_UNAVAILABLE' // 503
  | 'AI_PROVIDER_ERROR' // 502
  | 'INTERNAL_ERROR'; // 500

// ---------------------------------------------------------------------------
// Enumerations
// ---------------------------------------------------------------------------
export type Role = 'EMPLOYEE' | 'AGENT' | 'TEAM_LEAD' | 'ADMIN' | 'AUDITOR';

export type Permission =
  | 'TICKET_CREATE'
  | 'TICKET_VIEW_OWN'
  | 'TICKET_VIEW_TEAM'
  | 'TICKET_VIEW_ALL'
  | 'TICKET_COMMENT_PUBLIC'
  | 'TICKET_COMMENT_INTERNAL'
  | 'TICKET_EDIT'
  | 'TICKET_ASSIGN_SELF'
  | 'TICKET_ASSIGN_TEAM'
  | 'TICKET_TRANSITION'
  | 'TICKET_ATTACH'
  | 'KB_VIEW'
  | 'KB_VIEW_STAFF'
  | 'KB_EDIT'
  | 'KB_PUBLISH'
  | 'AI_SELF_SERVICE'
  | 'AI_ASSIST'
  | 'AI_INSIGHTS'
  | 'AI_CONFIGURE'
  | 'ANALYTICS_PERSONAL'
  | 'ANALYTICS_TEAM'
  | 'ANALYTICS_ORG'
  | 'SLA_VIEW'
  | 'SLA_MANAGE'
  | 'TEAM_VIEW'
  | 'TEAM_MANAGE'
  | 'USER_MANAGE'
  | 'CATEGORY_MANAGE'
  | 'SETTINGS_MANAGE'
  | 'AUDIT_VIEW'
  | 'AUDIT_EXPORT';

export type TicketType = 'INCIDENT' | 'SERVICE_REQUEST';
export type TicketStatus =
  | 'NEW'
  | 'TRIAGED'
  | 'IN_PROGRESS'
  | 'WAITING_FOR_USER'
  | 'RESOLVED'
  | 'CLOSED'
  | 'REOPENED';
export type Priority = 'CRITICAL' | 'HIGH' | 'MEDIUM' | 'LOW';
/** Used for both impact and urgency. */
export type Level = 'LOW' | 'MEDIUM' | 'HIGH';
export type SlaState = 'ON_TRACK' | 'AT_RISK' | 'BREACHED' | 'PAUSED' | 'MET' | 'NONE';
export type CommentVisibility = 'PUBLIC' | 'INTERNAL';
export type TeamRole = 'MEMBER' | 'LEAD';
export type UserStatus = 'ACTIVE' | 'DISABLED';
export type KbStatus = 'DRAFT' | 'PUBLISHED' | 'ARCHIVED';
export type KbAudience = 'ALL' | 'STAFF';
export type AiState = 'CONFIGURED' | 'UNAVAILABLE' | 'DISABLED' | 'DEMO';
export type Confidence = 'LOW' | 'MEDIUM' | 'HIGH';
export type TicketLinkType = 'RELATED' | 'DUPLICATE';
export type AiFeature =
  | 'TRIAGE'
  | 'KB_RECOMMENDATIONS'
  | 'SUMMARY'
  | 'SUGGEST_REPLY'
  | 'NL_SEARCH'
  | 'INSIGHTS';

export type NotificationType =
  | 'TICKET_CREATED'
  | 'TICKET_ASSIGNED'
  | 'TICKET_REASSIGNED'
  | 'COMMENT_ADDED'
  | 'AGENT_RESPONSE'
  | 'STATUS_CHANGED'
  | 'SLA_WARNING'
  | 'SLA_BREACHED'
  | 'TICKET_RESOLVED'
  | 'TICKET_REOPENED';

export type TicketEventType =
  | 'CREATED'
  | 'STATUS_CHANGED'
  | 'ASSIGNED'
  | 'REASSIGNED'
  | 'UNASSIGNED'
  | 'TEAM_CHANGED'
  | 'PRIORITY_CHANGED'
  | 'CATEGORY_CHANGED'
  | 'FIELDS_UPDATED'
  | 'COMMENT_ADDED'
  | 'INTERNAL_NOTE_ADDED'
  | 'ATTACHMENT_ADDED'
  | 'ATTACHMENT_REMOVED'
  | 'LINK_ADDED'
  | 'LINK_REMOVED'
  | 'SLA_WARNING'
  | 'SLA_BREACHED'
  | 'SLA_PAUSED'
  | 'SLA_RESUMED'
  | 'RESOLVED'
  | 'CLOSED'
  | 'AUTO_CLOSED'
  | 'REOPENED';

// ---------------------------------------------------------------------------
// Shared references
// ---------------------------------------------------------------------------
export interface UserRef {
  id: Uuid;
  displayName: string;
  /** Null when the viewer is not support staff. */
  email: string | null;
}
export interface TeamRef {
  id: Uuid;
  name: string;
}
export interface CategoryRef {
  id: Uuid;
  name: string;
}
export interface LabelCount {
  label: string;
  count: number;
}

// ---------------------------------------------------------------------------
// Meta / configuration
// ---------------------------------------------------------------------------
export interface AppConfig {
  appName: string;
  version: string;
  upload: { maxFileSizeBytes: number; allowedExtensions: string[]; maxFilesPerTicketRequest: number };
  limits: { titleMax: number; descriptionMax: number; commentMax: number; resolutionSummaryMax: number };
  passwordPolicy: { minLength: number; maxLength: number; description: string };
  workflow: { reopenWindowDays: number; autoCloseAfterDays: number };
  websocketPath: string;
}

// ---------------------------------------------------------------------------
// Authentication
// ---------------------------------------------------------------------------
export interface LoginRequest {
  email: string;
  password: string;
}
export interface ChangePasswordRequest {
  currentPassword: string;
  newPassword: string;
}
export interface TeamMembershipDto {
  teamId: Uuid;
  teamName: string;
  teamRole: TeamRole;
}
export interface CurrentUser {
  id: Uuid;
  email: string;
  displayName: string;
  roles: Role[];
  /** Effective permissions (role permissions plus direct grants). UI hints only. */
  permissions: Permission[];
  teams: TeamMembershipDto[];
  mustChangePassword: boolean;
}

// ---------------------------------------------------------------------------
// Tickets
// ---------------------------------------------------------------------------
export interface TicketSummary {
  id: Uuid;
  ticketNumber: string;
  title: string;
  ticketType: TicketType;
  status: TicketStatus;
  priority: Priority;
  category: CategoryRef;
  team: TeamRef | null;
  requester: UserRef;
  assignee: UserRef | null;
  slaState: SlaState;
  resolutionDueAt: IsoInstant | null;
  createdAt: IsoInstant;
  updatedAt: IsoInstant;
}

export interface SlaClock {
  dueAt: IsoInstant | null;
  state: SlaState;
  metAt: IsoInstant | null;
  breachedAt: IsoInstant | null;
  /** Business minutes left until dueAt (negative once overdue). Null when not applicable. */
  remainingMinutes: number | null;
}
export interface SlaSummary {
  policyName: string;
  /** Worst state of the two clocks (BREACHED > AT_RISK > PAUSED > ON_TRACK > MET). */
  state: SlaState;
  paused: boolean;
  firstResponse: SlaClock;
  resolution: SlaClock;
}

export interface TransitionOption {
  to: TicketStatus;
  /** Server-provided button label, e.g. "Confirm resolution". */
  label: string;
  requiresComment: boolean;
  requiresResolutionSummary: boolean;
}

export interface TicketActions {
  canEdit: boolean;
  canAssign: boolean;
  /** Agent may take an unassigned ticket from an authorised queue. */
  canAcceptForSelf: boolean;
  canCommentPublic: boolean;
  canCommentInternal: boolean;
  canAttach: boolean;
  canLinkTickets: boolean;
  canUseAi: boolean;
}

export interface RelatedTicket {
  id: Uuid;
  ticketNumber: string;
  title: string;
  status: TicketStatus;
  linkType: TicketLinkType;
}

export interface TicketDetail {
  id: Uuid;
  ticketNumber: string;
  title: string;
  description: string;
  ticketType: TicketType;
  status: TicketStatus;
  priority: Priority;
  impact: Level;
  urgency: Level;
  category: CategoryRef;
  team: TeamRef | null;
  requester: UserRef;
  assignee: UserRef | null;
  tags: string[];
  createdAt: IsoInstant;
  updatedAt: IsoInstant;
  firstResponseAt: IsoInstant | null;
  resolvedAt: IsoInstant | null;
  closedAt: IsoInstant | null;
  reopenCount: number;
  resolutionSummary: string | null;
  sla: SlaSummary | null;
  relatedTickets: RelatedTicket[];
  allowedTransitions: TransitionOption[];
  actions: TicketActions;
}

export interface CreateTicketRequest {
  title: string; // 5..200
  description: string; // 10..10000
  ticketType: TicketType;
  categoryId: Uuid;
  impact: Level;
  urgency: Level;
  tags?: string[]; // max 8, each 2..30 chars
}

/** PATCH semantics: omitted fields are unchanged. Staff only. */
export interface UpdateTicketRequest {
  title?: string;
  categoryId?: Uuid;
  priority?: Priority;
  impact?: Level;
  urgency?: Level;
  tags?: string[];
  /** Required when priority is overridden. */
  reason?: string;
}

export interface TransitionRequest {
  to: TicketStatus;
  comment?: string;
  resolutionSummary?: string;
}

export interface AssignRequest {
  /** Null unassigns the ticket (returns it to the team queue). */
  assigneeId: Uuid | null;
  /** Provide to move the ticket to a different team queue. */
  teamId?: Uuid | null;
  reason?: string;
}

export interface LinkTicketRequest {
  relatedTicketId: Uuid;
  linkType: TicketLinkType;
}

export interface TicketSearchParams {
  /** Matches ticket number prefix or words in title/description. */
  q?: string;
  status?: TicketStatus[];
  priority?: Priority[];
  ticketType?: TicketType;
  categoryId?: Uuid;
  teamId?: Uuid;
  assigneeId?: Uuid;
  /** Visibility scope; the server intersects it with what the caller may see. */
  scope?: 'MY_REQUESTS' | 'ASSIGNED_TO_ME' | 'MY_TEAMS' | 'ALL';
  assignment?: 'UNASSIGNED' | 'ASSIGNED';
  slaState?: Array<'AT_RISK' | 'BREACHED'>;
  /** True: only tickets whose resolution deadline has passed and are still open. */
  overdue?: boolean;
  /** True: only open tickets (not RESOLVED/CLOSED). */
  open?: boolean;
  createdFrom?: IsoDate;
  createdTo?: IsoDate;
  page?: number;
  size?: number;
  /** "field,direction", fields: createdAt | updatedAt | priority | status | ticketNumber | resolutionDueAt. */
  sort?: string;
}

export interface TicketComment {
  id: Uuid;
  author: UserRef;
  body: string;
  visibility: CommentVisibility;
  /** True when an agent started from an AI-suggested draft and reviewed/sent it. */
  aiAssisted: boolean;
  createdAt: IsoInstant;
}
export interface CreateCommentRequest {
  body: string; // 1..5000
  visibility: CommentVisibility;
  aiAssisted?: boolean;
}

export interface TicketEvent {
  id: Uuid;
  type: TicketEventType;
  actor: UserRef | null; // null for system events (SLA scheduler, auto-close)
  createdAt: IsoInstant;
  visibility: CommentVisibility;
  /** Server-rendered one-line description, safe to show as text. */
  summary: string;
  details: Record<string, string>;
}

export interface Attachment {
  id: Uuid;
  fileName: string;
  contentType: string;
  sizeBytes: number;
  /** Internal attachments are hidden from the requester. */
  internal: boolean;
  uploadedBy: UserRef;
  uploadedAt: IsoInstant;
}

// ---------------------------------------------------------------------------
// Teams, users, categories
// ---------------------------------------------------------------------------
export interface Team {
  id: Uuid;
  name: string;
  description: string | null;
  active: boolean;
  memberCount: number;
  leads: UserRef[];
}
export interface TeamMember {
  userId: Uuid;
  displayName: string;
  email: string;
  teamRole: TeamRole;
  openTickets: number;
}
export interface TeamUpsertRequest {
  name: string;
  description?: string | null;
  active?: boolean;
}
export interface TeamMembersUpdateRequest {
  members: Array<{ userId: Uuid; teamRole: TeamRole }>;
}

export interface Category {
  id: Uuid;
  name: string;
  description: string | null;
  /** Null means the category applies to both incidents and service requests. */
  ticketType: TicketType | null;
  defaultTeam: TeamRef | null;
  active: boolean;
}
export interface CategoryUpsertRequest {
  name: string;
  description?: string | null;
  ticketType?: TicketType | null;
  defaultTeamId?: Uuid | null;
  active?: boolean;
}

export interface AdminUser {
  id: Uuid;
  email: string;
  displayName: string;
  status: UserStatus;
  roles: Role[];
  /** Permissions granted directly, on top of the roles. */
  extraPermissions: Permission[];
  teams: TeamMembershipDto[];
  mustChangePassword: boolean;
  lastLoginAt: IsoInstant | null;
  createdAt: IsoInstant;
}
export interface CreateUserRequest {
  email: string;
  displayName: string;
  roles: Role[];
  temporaryPassword: string;
}
export interface UpdateUserRequest {
  displayName: string;
  status: UserStatus;
  roles: Role[];
  extraPermissions: Permission[];
}
export interface ResetPasswordRequest {
  temporaryPassword: string;
}

// ---------------------------------------------------------------------------
// SLA
// ---------------------------------------------------------------------------
export interface SlaPolicy {
  id: Uuid;
  name: string;
  ticketType: TicketType;
  priority: Priority;
  /** Null means a 24x7 calendar (wall-clock minutes). */
  businessCalendarId: Uuid | null;
  businessCalendarName: string | null;
  firstResponseMinutes: number;
  resolutionMinutes: number;
  /** Percent of the target after which a ticket is AT_RISK and escalated (1..99). */
  escalationThresholdPercent: number;
  active: boolean;
}
export interface SlaPolicyUpsertRequest {
  name: string;
  ticketType: TicketType;
  priority: Priority;
  businessCalendarId: Uuid | null;
  firstResponseMinutes: number;
  resolutionMinutes: number;
  escalationThresholdPercent: number;
  active: boolean;
}
export interface BusinessCalendar {
  id: Uuid;
  name: string;
  /** IANA timezone id, e.g. "Asia/Kolkata". */
  timezone: string;
  /** ISO weekday numbers, 1 = Monday ... 7 = Sunday. */
  workDays: number[];
  startTime: string; // "HH:mm"
  endTime: string; // "HH:mm"
  holidays: Array<{ date: IsoDate; name: string }>;
}
export interface BusinessCalendarUpsertRequest {
  name: string;
  timezone: string;
  workDays: number[];
  startTime: string;
  endTime: string;
  holidays: Array<{ date: IsoDate; name: string }>;
}

// ---------------------------------------------------------------------------
// Knowledge base
// ---------------------------------------------------------------------------
export interface KbArticleSummary {
  id: Uuid;
  title: string;
  summary: string;
  /** Search hit excerpt (plain text) when the list came from a search query. */
  excerpt: string | null;
  category: CategoryRef | null;
  tags: string[];
  status: KbStatus;
  audience: KbAudience;
  author: UserRef;
  createdAt: IsoInstant;
  updatedAt: IsoInstant;
  publishedAt: IsoInstant | null;
  helpfulCount: number;
  notHelpfulCount: number;
  /** Relevance score when produced by search/recommendation, otherwise null. */
  rank: number | null;
}
export interface KbArticleDetail extends KbArticleSummary {
  /** Markdown subset: headings, paragraphs, lists, bold/italic, inline/fenced code, http(s) links. */
  content: string;
  version: number;
  related: KbArticleSummary[];
  myFeedback: 'HELPFUL' | 'NOT_HELPFUL' | null;
  actions: { canEdit: boolean; canPublish: boolean; canArchive: boolean; canDelete: boolean };
}
export interface KbArticleRevision {
  version: number;
  title: string;
  summary: string;
  content: string;
  changeNote: string | null;
  editor: UserRef;
  createdAt: IsoInstant;
}
export interface KbArticleUpsertRequest {
  title: string;
  summary: string;
  content: string;
  categoryId: Uuid | null;
  tags: string[];
  audience: KbAudience;
  changeNote?: string;
  /** Version the editor started from; when the article has moved on the API answers 409. */
  baseVersion?: number;
}
export interface KbFeedbackRequest {
  helpful: boolean;
}
export interface KbFeedbackResult {
  helpfulCount: number;
  notHelpfulCount: number;
  myFeedback: 'HELPFUL' | 'NOT_HELPFUL' | null;
}
export interface KbSearchParams {
  q?: string;
  categoryId?: Uuid;
  tag?: string;
  status?: KbStatus;
  audience?: KbAudience;
  /** True: only my own articles (drafts included). Staff only. */
  mine?: boolean;
  /** 'relevance' (default with q), 'updatedAt,desc', 'publishedAt,desc', 'title,asc', 'helpful,desc'. */
  sort?: string;
  page?: number;
  size?: number;
}

// ---------------------------------------------------------------------------
// Notifications and realtime
// ---------------------------------------------------------------------------
export interface AppNotification {
  id: Uuid;
  type: NotificationType;
  title: string;
  body: string;
  ticketId: Uuid | null;
  ticketNumber: string | null;
  read: boolean;
  createdAt: IsoInstant;
}
export interface UnreadCount {
  count: number;
}
export interface NotificationSetting {
  eventType: NotificationType;
  inAppEnabled: boolean;
  emailEnabled: boolean;
}

/** Messages pushed by the server on the WebSocket at AppConfig.websocketPath (/api/v1/ws). The client never sends data. */
export type WsMessage =
  | { type: 'connected'; userId: Uuid }
  | { type: 'notification'; notification: AppNotification; unreadCount: number }
  | {
      type: 'ticket.updated';
      ticketId: Uuid;
      ticketNumber: string;
      change: 'CREATED' | 'STATUS' | 'ASSIGNMENT' | 'COMMENT' | 'FIELDS' | 'SLA' | 'ATTACHMENT';
    };

// ---------------------------------------------------------------------------
// Analytics
// ---------------------------------------------------------------------------
export interface ActivityItem {
  at: IsoInstant;
  ticketId: Uuid | null;
  ticketNumber: string | null;
  summary: string;
}
export interface OpenResolvedPoint {
  date: IsoDate;
  opened: number;
  resolved: number;
}
export interface SlaTrendPoint {
  date: IsoDate;
  /** Null on days where no SLA clock concluded. */
  compliancePercent: number | null;
  met: number;
  breached: number;
}
export interface AgentWorkload {
  userId: Uuid;
  displayName: string;
  open: number;
  atRisk: number;
  overdue: number;
}

export interface EmployeeDashboard {
  openTickets: number;
  waitingForResponse: number;
  resolvedLast30Days: number;
  recentTickets: TicketSummary[];
  recentActivity: ActivityItem[];
}
export interface AgentDashboard {
  assignedOpen: number;
  unassignedInMyQueues: number;
  highPriorityOpen: number;
  atRisk: number;
  overdue: number;
  workloadByStatus: LabelCount[];
  myStats: {
    resolvedLast30Days: number;
    avgFirstResponseMinutes: number | null;
    avgResolutionMinutes: number | null;
    slaCompliancePercent: number | null;
  };
  /** Up to 10 tickets needing attention, most urgent SLA first. */
  attentionQueue: TicketSummary[];
  recentActivity: ActivityItem[];
}
export interface TeamAnalytics {
  team: TeamRef | null; // null = organisation-wide (admin only)
  availableTeams: TeamRef[];
  periodDays: number;
  backlog: number;
  open: number;
  unassigned: number;
  overdue: number;
  atRisk: number;
  createdInPeriod: number;
  resolvedInPeriod: number;
  slaCompliancePercent: number | null;
  avgFirstResponseMinutes: number | null;
  avgResolutionMinutes: number | null;
  openVsResolved: OpenResolvedPoint[];
  slaTrend: SlaTrendPoint[];
  workloadByAgent: AgentWorkload[];
  volumeByCategory: LabelCount[];
  volumeByPriority: LabelCount[];
  statusDistribution: LabelCount[];
  recurringKeywords: LabelCount[];
}
export interface AdminDashboard {
  periodDays: number;
  totalTickets: number;
  openTickets: number;
  createdInPeriod: number;
  resolvedInPeriod: number;
  overdue: number;
  unassigned: number;
  activeUsers: number;
  teamCount: number;
  slaCompliancePercent: number | null;
  avgFirstResponseMinutes: number | null;
  avgResolutionMinutes: number | null;
  statusDistribution: LabelCount[];
  categoryDistribution: LabelCount[];
  priorityDistribution: LabelCount[];
  slaTrend: SlaTrendPoint[];
  openVsResolved: OpenResolvedPoint[];
  agentPerformance: Array<{
    userId: Uuid;
    displayName: string;
    open: number;
    resolvedInPeriod: number;
    avgResolutionMinutes: number | null;
  }>;
  recentAuditEvents: AuditEvent[];
  health: SystemStatus;
}
export interface AuditorDashboard {
  eventsLast24h: number;
  eventsLast7d: number;
  adminChangesLast30d: number;
  permissionChangesLast30d: number;
  slaBreachesLast30d: number;
  actionBreakdown: LabelCount[];
  recentEvents: AuditEvent[];
}

// ---------------------------------------------------------------------------
// AI
// ---------------------------------------------------------------------------
export interface AiStatus {
  state: AiState;
  provider: string | null;
  model: string | null;
  /** Human-readable explanation, e.g. setup instructions when UNAVAILABLE. Never contains secrets. */
  message: string;
  features: Record<AiFeature, boolean>;
  limits: { perMinute: number; perDay: number; usedToday: number };
}
/** An AI-written suggestion for a person to read, edit and accept; mirrors AiTextDto. */
export interface AiText {
  text: string;
  provider: string;
  model: string;
  /** True when the text is a labelled placeholder from the demo provider, not a model answer. */
  demo: boolean;
}
export interface AiTriageRequest {
  /** Triage an existing ticket... */
  ticketId?: Uuid;
  /** ...or a draft that has not been submitted yet. */
  title?: string;
  description?: string;
}
export interface TriageSuggestion {
  label: 'AI_SUGGESTION';
  category: CategoryRef | null;
  ticketType: TicketType | null;
  priority: Priority | null;
  impact: Level | null;
  urgency: Level | null;
  keywords: string[];
  summary: string;
  recommendedTeam: TeamRef | null;
  confidence: Confidence;
  rationale: string;
  generatedAt: IsoInstant;
  model: string;
}
export interface AiKbRecommendationRequest {
  ticketId?: Uuid;
  title?: string;
  /** Required when ticketId is absent. */
  description?: string;
}
export interface KbRecommendation {
  article: KbArticleSummary;
  /** One-line explanation of why it fits, only when AI produced it. */
  relevanceNote: string | null;
}
export interface AiKbRecommendations {
  recommendations: KbRecommendation[];
  /** False when results came from keyword/full-text retrieval only. */
  aiAssisted: boolean;
  notice: string | null;
}
export interface AiSummaryResponse {
  sections: {
    reportedProblem: string;
    investigation: string;
    findings: string;
    actionsTaken: string;
    outstandingQuestions: string;
    currentStatus: string;
    suggestedNextSteps: string;
  };
  aiGenerated: true;
  generatedAt: IsoInstant;
  model: string;
  disclaimer: string;
}
export interface AiSuggestReplyRequest {
  tone?: 'FRIENDLY' | 'FORMAL' | 'CONCISE';
  /** Optional agent guidance, max 500 chars. */
  instruction?: string;
}
export interface AiSuggestedReply {
  draft: string;
  referencedArticles: Array<{ id: Uuid; title: string }>;
  aiGenerated: true;
  generatedAt: IsoInstant;
  model: string;
  notice: string;
}
export interface AiSearchInterpretRequest {
  query: string; // max 300
}
/** Validated filter proposal. The caller applies it through the normal ticket search. */
export interface TicketSearchSpec {
  status?: TicketStatus[];
  priority?: Priority[];
  ticketType?: TicketType;
  categoryId?: Uuid;
  categoryName?: string;
  scope?: 'ASSIGNED_TO_ME' | 'MY_TEAMS' | 'ALL';
  assignment?: 'UNASSIGNED' | 'ASSIGNED';
  overdue?: boolean;
  open?: boolean;
  slaState?: Array<'AT_RISK' | 'BREACHED'>;
  textQuery?: string;
  createdWithinDays?: number;
}
export interface AiSearchInterpretation {
  filters: TicketSearchSpec;
  explanation: string;
  needsClarification: boolean;
  clarificationQuestion: string | null;
  aiGenerated: true;
}
export interface RecurringInsights {
  periodDays: number;
  /** Plain database statistics, not AI output. */
  statistics: { totalTickets: number; topCategories: LabelCount[]; topKeywords: LabelCount[] };
  kbGaps: Array<{ category: string; keyword: string; ticketCount: number }>;
  /** AI-written interpretation of the statistics above; null when AI is unavailable. */
  interpretation: { text: string; aiGenerated: true; generatedAt: IsoInstant; model: string } | null;
  aiAvailable: boolean;
}
export interface AiAdminConfig {
  enabled: boolean;
  /** Model override stored in the database; null = use the server default. */
  model: string | null;
  /** Server-side facts, read-only. */
  providerConfigured: boolean;
  provider: string | null;
  defaultModel: string | null;
  demoMode: boolean;
  features: Record<AiFeature, boolean>;
  perUserPerMinute: number;
  perUserPerDay: number;
}
export interface AiAdminConfigUpdate {
  enabled: boolean;
  model?: string | null;
  features: Record<AiFeature, boolean>;
  perUserPerMinute: number;
  perUserPerDay: number;
}

// ---------------------------------------------------------------------------
// Administration, audit, system
// ---------------------------------------------------------------------------
export interface AppSetting {
  key: string;
  value: string;
  type: 'BOOLEAN' | 'INTEGER' | 'STRING';
  group: 'WORKFLOW' | 'GENERAL';
  description: string;
}
export interface UpdateSettingRequest {
  value: string;
}

export interface AuditEvent {
  id: Uuid;
  occurredAt: IsoInstant;
  actor: UserRef | null;
  action: string;
  entityType: string;
  entityId: string | null;
  summary: string;
  details: Record<string, string>;
  correlationId: string | null;
  clientIp: string | null;
}
export interface AuditSearchParams {
  actorId?: Uuid;
  action?: string;
  entityType?: string;
  q?: string;
  from?: IsoDate;
  to?: IsoDate;
  page?: number;
  size?: number;
}

export interface SystemStatus {
  app: { name: string; version: string; environment: string };
  database: { status: 'UP' | 'DOWN' };
  ai: { state: AiState; provider: string | null; model: string | null };
  email: { mode: 'SMTP' | 'LOG_ONLY' };
  storage: { mode: 'LOCAL' | 'S3' };
  scheduler: {
    slaCheckLastRunAt: IsoInstant | null;
    /** Short reason when the last run failed, otherwise null. */
    slaCheckLastError: string | null;
    autoCloseLastRunAt: IsoInstant | null;
    autoCloseLastError: string | null;
  };
  websocket: { connectedUsers: number };
  checkedAt: IsoInstant;
}
