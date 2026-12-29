import { Permission } from '../core/api/api.models';

export interface NavItem {
  label: string;
  path: string;
  icon: string;
  /** Shown when the user holds at least one of these permissions; omitted means everybody. */
  any?: Permission[];
}

export interface NavGroup {
  label: string;
  items: NavItem[];
}

/** The navigation. What the user can see is a convenience: the server enforces access on every call. */
export const NAV: NavGroup[] = [
  {
    label: '',
    items: [
      { label: 'Dashboard', path: '/dashboard', icon: 'space_dashboard' },
      { label: 'Tickets', path: '/tickets', icon: 'confirmation_number', any: ['TICKET_VIEW_OWN', 'TICKET_VIEW_TEAM', 'TICKET_VIEW_ALL'] },
      { label: 'Knowledge base', path: '/kb', icon: 'menu_book', any: ['KB_VIEW'] },
      { label: 'Notifications', path: '/notifications', icon: 'notifications', any: ['TICKET_VIEW_OWN', 'TICKET_VIEW_TEAM', 'TICKET_VIEW_ALL'] },
    ],
  },
  {
    label: 'Insight',
    items: [
      { label: 'Analytics', path: '/analytics', icon: 'monitoring', any: ['ANALYTICS_TEAM', 'ANALYTICS_ORG'] },
      { label: 'Recurring problems', path: '/insights', icon: 'lightbulb', any: ['AI_INSIGHTS'] },
      { label: 'SLA policies', path: '/sla', icon: 'timer', any: ['SLA_VIEW'] },
      { label: 'Teams', path: '/teams', icon: 'groups', any: ['TEAM_VIEW', 'TEAM_MANAGE'] },
    ],
  },
  {
    label: 'Administration',
    items: [
      { label: 'Users', path: '/admin/users', icon: 'group', any: ['USER_MANAGE'] },
      { label: 'Categories', path: '/admin/categories', icon: 'category', any: ['CATEGORY_MANAGE'] },
      { label: 'Settings', path: '/admin/settings', icon: 'tune', any: ['SETTINGS_MANAGE'] },
      { label: 'Notification rules', path: '/admin/notifications', icon: 'notification_settings', any: ['SETTINGS_MANAGE'] },
      { label: 'AI configuration', path: '/admin/ai', icon: 'smart_toy', any: ['AI_CONFIGURE'] },
      { label: 'System status', path: '/admin/system', icon: 'monitor_heart', any: ['SETTINGS_MANAGE'] },
    ],
  },
  {
    label: 'Compliance',
    items: [{ label: 'Audit log', path: '/audit', icon: 'fact_check', any: ['AUDIT_VIEW'] }],
  },
];
