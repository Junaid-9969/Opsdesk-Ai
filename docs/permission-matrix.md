# Permission matrix

The five roles and the permissions they carry. **This file is generated from `backend/src/main/java/com/opsdesk/security/Role.java` and `Permission.java`** (the code is the source of truth; `RoleTest` guards the same matrix). A user can hold several roles — their permissions are the union — and an administrator can grant single extra permissions to one user.

A permission is necessary but not always sufficient: ticket permissions are further limited to the tickets the person may see (see [security.md](security.md#who-can-see-which-ticket)). The backend enforces every row with `@PreAuthorize`; hiding a button in the UI is only a convenience.

| Permission | What it allows | Employee | Agent | Team lead | Admin | Auditor |
|---|---|:--:|:--:|:--:|:--:|:--:|
| **Tickets** | | | | | | |
| `TICKET_CREATE` | Open a ticket (incident or service request) for oneself. | ✔ | ✔ | ✔ | ✔ |  |
| `TICKET_VIEW_OWN` | See, and follow up on, tickets one requested. | ✔ | ✔ | ✔ | ✔ |  |
| `TICKET_VIEW_TEAM` | See tickets assigned to oneself and tickets of the teams one belongs to. |  | ✔ | ✔ | ✔ |  |
| `TICKET_VIEW_ALL` | See every ticket in the organisation. |  |  |  | ✔ |  |
| `TICKET_COMMENT_PUBLIC` | Write messages the requester can read. | ✔ | ✔ | ✔ | ✔ |  |
| `TICKET_COMMENT_INTERNAL` | Write internal notes (never visible to the requester) and read them. |  | ✔ | ✔ | ✔ |  |
| `TICKET_EDIT` | Change title, description, category, impact, urgency and tags; link tickets. |  | ✔ | ✔ | ✔ |  |
| `TICKET_ASSIGN_SELF` | Accept a ticket (assign it to oneself). |  | ✔ | ✔ | ✔ |  |
| `TICKET_ASSIGN_TEAM` | Assign tickets to other people or teams (for the teams one leads; everywhere for administrators). |  |  | ✔ | ✔ |  |
| `TICKET_TRANSITION` | Change the status as staff: triage, start, ask the requester, resolve, close, reopen. |  | ✔ | ✔ | ✔ |  |
| `TICKET_ATTACH` | Attach files to a ticket. Reserved: attachments are not part of this release. | ✔ | ✔ | ✔ | ✔ |  |
| **Knowledge base** | | | | | | |
| `KB_VIEW` | Read published knowledge-base articles meant for everyone. | ✔ | ✔ | ✔ | ✔ |  |
| `KB_VIEW_STAFF` | Read articles that are marked staff-only. |  | ✔ | ✔ | ✔ |  |
| `KB_EDIT` | Write and edit article drafts. |  | ✔ | ✔ | ✔ |  |
| `KB_PUBLISH` | Publish, unpublish and archive articles. |  |  | ✔ | ✔ |  |
| **AI** | | | | | | |
| `AI_SELF_SERVICE` | Use the requester-side help while raising a ticket (suggested articles). | ✔ | ✔ | ✔ | ✔ |  |
| `AI_ASSIST` | Use the staff assistance on a ticket (summary, suggested reply, triage suggestion). Shows "unavailable" until a provider is configured. |  | ✔ | ✔ | ✔ |  |
| `AI_INSIGHTS` | See recurring-issue insights for the teams one leads. |  |  | ✔ | ✔ |  |
| `AI_CONFIGURE` | Switch AI features on or off and set usage limits. |  |  |  | ✔ |  |
| **Analytics** | | | | | | |
| `ANALYTICS_PERSONAL` | Own dashboard (own requests). | ✔ | ✔ | ✔ | ✔ |  |
| `ANALYTICS_TEAM` | Team dashboard and CSV report for the teams one leads. |  |  | ✔ | ✔ |  |
| `ANALYTICS_ORG` | Organisation-wide dashboard and reports. |  |  |  | ✔ |  |
| **SLA** | | | | | | |
| `SLA_VIEW` | See SLA policies and the SLA clocks on tickets. |  | ✔ | ✔ | ✔ |  |
| `SLA_MANAGE` | Create and edit SLA policies and the business calendar. Granted to individual team leads by an administrator; not part of the team-lead role. |  |  |  | ✔ |  |
| **Administration** | | | | | | |
| `TEAM_VIEW` | See teams and their members. |  | ✔ | ✔ | ✔ |  |
| `TEAM_MANAGE` | Create teams and change their members. |  |  |  | ✔ |  |
| `USER_MANAGE` | Create and edit users, roles and extra permissions; deactivate; reset passwords. |  |  |  | ✔ |  |
| `CATEGORY_MANAGE` | Create and edit ticket categories and their default teams. |  |  |  | ✔ |  |
| `SETTINGS_MANAGE` | Change application settings. |  |  |  | ✔ |  |
| **Audit** | | | | | | |
| `AUDIT_VIEW` | Read the audit log. |  |  |  | ✔ | ✔ |
| `AUDIT_EXPORT` | Export the audit log as CSV. Only the auditor role has it (separation of duties). |  |  |  |  | ✔ |

## How the roles relate

- **Agent** = Employee + working on tickets of one's teams, internal notes, knowledge-base editing.
- **Team lead** = Agent + assigning within the teams they lead, publishing articles, team analytics and insights. Reach is limited to the teams they *lead*, not the whole organisation.
- **Admin** = every permission except `AUDIT_EXPORT`: administrators can read the audit log but cannot export it.
- **Auditor** = read-only access to the audit log (view + export). An auditor cannot read ticket content.

Totals: Employee 7, Agent 17, Team lead 21, Admin 30, Auditor 2 of 31 permissions.
