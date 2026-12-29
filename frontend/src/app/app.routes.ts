import { Routes } from '@angular/router';
import { authGuard, guestGuard, requireAny } from './core/auth/guards';

export const routes: Routes = [
  {
    path: 'login',
    title: 'Sign in',
    canActivate: [guestGuard],
    loadComponent: () => import('./features/auth/login').then((m) => m.LoginComponent),
  },
  {
    path: 'change-password',
    title: 'Change password',
    canActivate: [authGuard],
    loadComponent: () => import('./features/auth/change-password').then((m) => m.ChangePasswordComponent),
  },
  {
    path: '',
    canActivate: [authGuard],
    loadComponent: () => import('./layout/shell').then((m) => m.ShellComponent),
    children: [
      { path: '', pathMatch: 'full', redirectTo: 'dashboard' },
      { path: 'dashboard', title: 'Dashboard', loadComponent: () => import('./features/dashboard/dashboard-home').then((m) => m.DashboardHomeComponent) },
      {
        path: 'tickets',
        canActivate: [requireAny('TICKET_VIEW_OWN', 'TICKET_VIEW_TEAM', 'TICKET_VIEW_ALL')],
        children: [
          { path: '', title: 'Tickets', loadComponent: () => import('./features/tickets/ticket-list').then((m) => m.TicketListComponent) },
          { path: 'new', title: 'New ticket', canActivate: [requireAny('TICKET_CREATE')], loadComponent: () => import('./features/tickets/ticket-create').then((m) => m.TicketCreateComponent) },
          { path: ':id', title: 'Ticket', loadComponent: () => import('./features/tickets/ticket-detail').then((m) => m.TicketDetailComponent) },
        ],
      },
      {
        path: 'kb',
        canActivate: [requireAny('KB_VIEW')],
        children: [
          { path: '', title: 'Knowledge base', loadComponent: () => import('./features/kb/kb-list').then((m) => m.KbListComponent) },
          { path: 'new', title: 'New article', canActivate: [requireAny('KB_EDIT')], loadComponent: () => import('./features/kb/kb-editor').then((m) => m.KbEditorComponent) },
          { path: ':id', title: 'Article', loadComponent: () => import('./features/kb/kb-detail').then((m) => m.KbDetailComponent) },
          { path: ':id/edit', title: 'Edit article', canActivate: [requireAny('KB_EDIT', 'KB_PUBLISH')], loadComponent: () => import('./features/kb/kb-editor').then((m) => m.KbEditorComponent) },
        ],
      },
      { path: 'notifications', title: 'Notifications', loadComponent: () => import('./features/notifications/notifications-page').then((m) => m.NotificationsPageComponent) },
      {
        path: 'admin',
        children: [
          { path: 'categories', title: 'Categories', canActivate: [requireAny('CATEGORY_MANAGE')], loadComponent: () => import('./features/admin/categories-page').then((m) => m.CategoriesPageComponent) },
          { path: 'settings', title: 'Settings', canActivate: [requireAny('SETTINGS_MANAGE')], loadComponent: () => import('./features/admin/settings-page').then((m) => m.SettingsPageComponent) },
          { path: 'notifications', title: 'Notification rules', canActivate: [requireAny('SETTINGS_MANAGE')], loadComponent: () => import('./features/admin/notification-rules-page').then((m) => m.NotificationRulesPageComponent) },
          { path: 'ai', title: 'AI configuration', canActivate: [requireAny('AI_CONFIGURE')], loadComponent: () => import('./features/admin/ai-config-page').then((m) => m.AiConfigPageComponent) },
          { path: 'system', title: 'System status', canActivate: [requireAny('SETTINGS_MANAGE')], loadComponent: () => import('./features/admin/system-status-page').then((m) => m.SystemStatusPageComponent) },
          { path: 'users', title: 'Users', canActivate: [requireAny('USER_MANAGE')], loadComponent: () => import('./features/admin/users-page').then((m) => m.UsersPageComponent) },
        ],
      },
      { path: 'teams', title: 'Teams', canActivate: [requireAny('TEAM_VIEW', 'TEAM_MANAGE')], loadComponent: () => import('./features/teams/teams-page').then((m) => m.TeamsPageComponent) },
      { path: 'sla', title: 'SLA policies', canActivate: [requireAny('SLA_VIEW')], loadComponent: () => import('./features/sla/sla-page').then((m) => m.SlaPageComponent) },
      { path: 'analytics', title: 'Analytics', canActivate: [requireAny('ANALYTICS_TEAM', 'ANALYTICS_ORG')], loadComponent: () => import('./features/analytics/analytics-page').then((m) => m.AnalyticsPageComponent) },
      { path: 'insights', title: 'Recurring problems', canActivate: [requireAny('AI_INSIGHTS')], loadComponent: () => import('./features/insights/insights-page').then((m) => m.InsightsPageComponent) },
      { path: 'audit', title: 'Audit log', canActivate: [requireAny('AUDIT_VIEW')], loadComponent: () => import('./features/audit/audit-page').then((m) => m.AuditPageComponent) },
      { path: 'forbidden', title: 'No access', loadComponent: () => import('./features/system/forbidden').then((m) => m.ForbiddenComponent) },
      { path: '**', title: 'Not found', loadComponent: () => import('./features/system/not-found').then((m) => m.NotFoundComponent) },
    ],
  },
];
