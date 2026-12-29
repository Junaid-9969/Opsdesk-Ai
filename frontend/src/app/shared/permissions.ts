import { Permission, Role } from '../core/api/api.models';

/** Every permission the backend knows, for the administrator's "extra permissions" picker. Order follows the backend enum. */
export const ALL_PERMISSIONS: Permission[] = [
  'TICKET_CREATE', 'TICKET_VIEW_OWN', 'TICKET_VIEW_TEAM', 'TICKET_VIEW_ALL', 'TICKET_COMMENT_PUBLIC', 'TICKET_COMMENT_INTERNAL',
  'TICKET_EDIT', 'TICKET_ASSIGN_SELF', 'TICKET_ASSIGN_TEAM', 'TICKET_TRANSITION', 'TICKET_ATTACH', 'KB_VIEW', 'KB_VIEW_STAFF',
  'KB_EDIT', 'KB_PUBLISH', 'AI_SELF_SERVICE', 'AI_ASSIST', 'AI_INSIGHTS', 'AI_CONFIGURE', 'ANALYTICS_PERSONAL', 'ANALYTICS_TEAM',
  'ANALYTICS_ORG', 'SLA_VIEW', 'SLA_MANAGE', 'TEAM_VIEW', 'TEAM_MANAGE', 'USER_MANAGE', 'CATEGORY_MANAGE', 'SETTINGS_MANAGE',
  'AUDIT_VIEW', 'AUDIT_EXPORT',
];

export const ALL_ROLES: Role[] = ['EMPLOYEE', 'AGENT', 'TEAM_LEAD', 'ADMIN', 'AUDITOR'];
