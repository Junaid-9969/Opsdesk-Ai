# Security

What the application does to protect people and data, where each protection lives in the code, and what it does **not** do.

## Summary

| Topic | Approach |
|---|---|
| Authentication | JSON sign-in endpoint, server-side **session** in PostgreSQL (Spring Session JDBC), `HttpOnly` cookie `OPSDESK_SESSION`. No token ever reaches JavaScript or browser storage |
| CSRF | Cookie `XSRF-TOKEN` (readable by the app) + header `X-XSRF-TOKEN` on every unsafe request; the token changes at sign-in |
| CORS | Exact origins from `OPSDESK_CORS_ALLOWED_ORIGINS`; wildcards are refused at start-up (credentials are allowed) |
| Authorisation | Roles are bundles of **permissions** ([permission-matrix.md](permission-matrix.md)); every endpoint has `@PreAuthorize`, services add resource-level checks; default is deny |
| Passwords | BCrypt (cost 12; `{bcrypt}`-prefixed so the algorithm can change later); policy: ≥ 10 characters, a letter and a number, not the e-mail name, not a notorious password, ≤ 72 bytes |
| Brute force | Failed sign-ins are counted per account (and per address, with a higher limit); over the limit → `429` + `Retry-After`; locking is temporary |
| Secrets | Only from environment variables; `.env` is git-ignored; `.env.example` holds placeholders; the AI key is read by the backend only |
| Transport | HTTPS is terminated in front of the app (see [deployment.md](deployment.md)); `prod` forces `Secure` cookies and sends HSTS |
| Audit | Append-only `audit_events` (database trigger), written in the same transaction as the change |

## Sign-in and session

* `POST /api/v1/auth/login` takes e-mail and password. A wrong password, an unknown account and a disabled account all return the
  **same** `401` with the same message, and a disabled account is checked *after* the password so timing does not tell them apart.
* A successful sign-in creates a **new session id** (no session fixation) and a new CSRF token.
* The session lasts `OPSDESK_SESSION_TIMEOUT` (default 8 h) of inactivity; `POST /auth/logout` destroys it on the server.
* On **every** request the user is reloaded from the database (`UserRefreshFilter`): disabling an account, removing a role or
  changing a team membership applies at once, with nothing to invalidate.
* An account with `must_change_password` (new administrator-created accounts, password resets, the bootstrap administrator) can
  call nothing except the authentication endpoints until it has chosen a new password.
* The frontend sends the visitor to `/login?returnUrl=…` after a `401`; the return address is accepted **only if it is a path of
  this application** (`safeReturnUrl`, covered by tests), so it cannot be abused as an open redirect.

## CSRF and cross-origin access

* The browser sends the session cookie automatically, therefore every unsafe request (`POST`, `PUT`, `PATCH`, `DELETE`) must also
  carry `X-XSRF-TOKEN`. Angular's `HttpClient` does this from the `XSRF-TOKEN` cookie. A request without the header is rejected with
  `403` (an end-to-end test checks this).
* If the token went stale (for example after the session was recreated) the frontend fetches a fresh one and retries the request
  **once**, with the new value.
* Cookies are `SameSite=Lax` by default. With the dev proxy or the nginx container the browser only ever talks to one origin.
* CORS is only needed when the frontend is hosted on a different origin than the API. Then list that exact origin in
  `OPSDESK_CORS_ALLOWED_ORIGINS` and use `SameSite=None` + HTTPS as described in [deployment.md](deployment.md).
* The WebSocket handshake checks the **origin** and the session, so another website cannot open a socket with a visitor's cookie.

## Who can see which ticket

One class (`TicketVisibility`) defines it, once as Java and once as the equivalent SQL filter, so lists, search, dashboards and
single-ticket reads cannot disagree:

* **Employees** see tickets they requested.
* **Agents and team leads** see tickets assigned to them and tickets of the teams they belong to.
* **Administrators** see every ticket.
* **Auditors** see **no** ticket content, only the audit log.
* A ticket the caller may not see **does not exist** for that caller: the answer is `404`, not `403`.
* **Internal notes** and internal events are shown only to staff who work that ticket — never to the requester, even if the requester
  also holds a staff role.
* Notifications contain ticket numbers, titles and status names, **never comment text**, so a notification cannot leak an internal note.

## Input and output handling

* Request bodies are validated with Bean Validation and explicit limits (`Limits`); unknown enum values, oversized text and malformed
  ids produce a field-level `400`, never a stack trace. List endpoints accept only whitelisted sort fields and a page size ≤ 100.
* All SQL uses bound parameters (`JdbcClient` named parameters or JPA); the only dynamic SQL pieces (sort columns) come from a
  whitelist.
* The UI renders text through Angular's escaping. The knowledge-base Markdown renderer escapes **all** HTML first and then produces a
  fixed set of tags; raw HTML in an article stays visible text. Links are limited to `http(s)`.
* Responses of the API carry `Content-Security-Policy: default-src 'none'`, `X-Content-Type-Options: nosniff`,
  `X-Frame-Options: DENY`, `Referrer-Policy: no-referrer` and a restrictive `Permissions-Policy`. The nginx image adds a strict CSP to the
  application files: scripts only from the application's own origin (no inline script), styles from the own origin plus the inline
  styles Angular Material needs, connections only to the own origin including its WebSocket.
* Errors use the uniform `ApiError` body with a **correlation id**; internals are never exposed. Passwords, tokens, comment text and
  AI prompts are never written to logs or the audit trail.

## Abuse protection

* Sign-in throttling as described above (state is in memory per backend instance; a shared limiter is the upgrade path if you scale
  out — see the class comment of `LoginRateLimiter`).
* Writes that people might double-submit (create ticket, add comment) honour an `Idempotency-Key`, so a retry never creates a duplicate.
* AI requests (when a provider is connected) are limited per user per minute and per day.
* Request bodies are limited in size (12 MB at nginx, smaller limits per field in the API).

## Secrets and configuration

* No secret is committed. `.gitignore` excludes `.env`; `.env.example` contains blank or placeholder values only.
* The `prod` profile reads **nothing** sensitive from files; use environment variables or your platform's secret store.
* Demo accounts exist only in the `dev` profile **and only if** `OPSDESK_SEED_PASSWORD` is set; the `prod` profile can never seed them.
* The first administrator is created from `OPSDESK_BOOTSTRAP_ADMIN_*` on an empty system and must change the password at the first
  sign-in. Remove those variables afterwards.
* The AI provider key (`OPSDESK_AI_API_KEY`) is used by the backend only; no endpoint returns it and the frontend has no way to read it.
* Actuator: only `/actuator/health` and `/actuator/info` are public; everything else needs `SETTINGS_MANAGE`. In `prod` only those two exist.

## Dependency and supply-chain hygiene

* `npm audit` on the frontend dependencies reported **0 known vulnerabilities** when the project was assembled (2026-11-21). Run it
  again before you deploy; new advisories appear all the time.
* The backend uses the Spring Boot 4.1.2 dependency-management BOM; versions are not pinned individually except springdoc.
  Dependabot is configured (`.github/dependabot.yml`) for Maven, npm, GitHub Actions and Docker.
* Backend dependencies could not be audited in the build environment of this release (no access to Maven Central there). Run
  `./mvnw org.owasp:dependency-check-maven:check` or enable GitHub's dependency graph/Dependabot alerts on your repository.

## What is deliberately not in this release

* **No multi-factor authentication or single sign-on** (the session design leaves room for both).
* **No attachment handling**, therefore no upload scanning (the table and the permission exist; the feature does not).
* **No rate limiting at the proxy** and no shared (multi-instance) login limiter.
* **No independent security review or penetration test.** The measures above are reasoned and covered by automated tests where
  noted, but you should review them before exposing the system to the internet. In particular, deploy only behind HTTPS.
