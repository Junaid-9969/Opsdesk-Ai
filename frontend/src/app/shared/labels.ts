import { LabelCount, Level, NotificationType, Priority, Role, SlaState, TicketStatus, TicketType } from '../core/api/api.models';

/** "WAITING_FOR_USER" becomes "Waiting for user". Used for any enum without a specific label. */
export function labelize(value: string | null | undefined): string {
  if (!value) {
    return '';
  }
  const text = value.replaceAll('_', ' ').toLowerCase();
  return text.charAt(0).toUpperCase() + text.slice(1);
}

export const STATUS_LABELS: Record<TicketStatus, string> = {
  NEW: 'New',
  TRIAGED: 'Triaged',
  IN_PROGRESS: 'In progress',
  WAITING_FOR_USER: 'Waiting for you',
  RESOLVED: 'Resolved',
  CLOSED: 'Closed',
  REOPENED: 'Reopened',
};

export const STATUS_ORDER: TicketStatus[] = ['NEW', 'TRIAGED', 'IN_PROGRESS', 'WAITING_FOR_USER', 'REOPENED', 'RESOLVED', 'CLOSED'];
export const PRIORITIES: Priority[] = ['CRITICAL', 'HIGH', 'MEDIUM', 'LOW'];
export const LEVELS: Level[] = ['LOW', 'MEDIUM', 'HIGH'];
export const TICKET_TYPES: Array<{ value: TicketType; label: string }> = [
  { value: 'INCIDENT', label: 'Incident (something is broken)' },
  { value: 'SERVICE_REQUEST', label: 'Service request (I need something)' },
];

export const SLA_LABELS: Record<SlaState, string> = {
  ON_TRACK: 'On track',
  AT_RISK: 'At risk',
  BREACHED: 'Breached',
  PAUSED: 'Paused',
  MET: 'Met',
  NONE: 'No SLA',
};

export const ROLE_LABELS: Record<Role, string> = {
  EMPLOYEE: 'Employee',
  AGENT: 'Agent',
  TEAM_LEAD: 'Team lead',
  ADMIN: 'Administrator',
  AUDITOR: 'Auditor',
};

export const NOTIFICATION_LABELS: Record<NotificationType, string> = {
  TICKET_CREATED: 'Ticket created',
  TICKET_ASSIGNED: 'Ticket assigned to you',
  TICKET_REASSIGNED: 'Ticket reassigned',
  COMMENT_ADDED: 'New comment',
  AGENT_RESPONSE: 'Agent responded',
  STATUS_CHANGED: 'Status changed',
  SLA_WARNING: 'SLA at risk',
  SLA_BREACHED: 'SLA breached',
  TICKET_RESOLVED: 'Ticket resolved',
  TICKET_REOPENED: 'Ticket reopened',
};

/** Status colours, keyed by the label shown to people, so charts and badges agree. */
export const STATUS_COLORS: Record<string, string> = {
  [STATUS_LABELS.NEW]: 'var(--od-c1)',
  [STATUS_LABELS.TRIAGED]: 'var(--od-c4)',
  [STATUS_LABELS.IN_PROGRESS]: 'var(--od-c2)',
  [STATUS_LABELS.WAITING_FOR_USER]: 'var(--od-c3)',
  [STATUS_LABELS.REOPENED]: 'var(--od-c5)',
  [STATUS_LABELS.RESOLVED]: 'var(--od-success)',
  [STATUS_LABELS.CLOSED]: 'var(--od-c6)',
};

export const PRIORITY_COLORS: Record<string, string> = {
  Critical: 'var(--od-c5)',
  High: 'var(--od-c3)',
  Medium: 'var(--od-c1)',
  Low: 'var(--od-c6)',
};

/** Chart rows arrive with enum names ("IN_PROGRESS"); this shows them in the words used everywhere else. */
export function statusCounts(items: LabelCount[]): LabelCount[] {
  return items.map((i) => ({ ...i, label: STATUS_LABELS[i.label as TicketStatus] ?? labelize(i.label) }));
}

export function enumCounts(items: LabelCount[]): LabelCount[] {
  return items.map((i) => ({ ...i, label: labelize(i.label) }));
}
