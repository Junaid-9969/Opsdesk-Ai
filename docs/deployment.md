# Deployment guide

How to run OpsDesk AI on a server for real users: what to configure, how to put HTTPS in front, how to back up, and how to
upgrade without losing data.

> **Honest status.** The Docker images, the compose file and the steps below were **not executed on a real server by the author**:
> the environment this project was built in has no Docker daemon and cannot reach Docker Hub. The configuration files are
> validated (`docker compose config`, `nginx -t`), the nginx behaviour was tested with a real nginx, and the application itself is
> described in [status.md](status.md). Treat the first deployment as a rehearsal: do it on a throw-away server first, with the
> smoke test in section 6.

## 1. What gets deployed

```
Browser --HTTPS--> TLS proxy (Caddy / platform load balancer)
                      |  plain http, private network
                      v
                 frontend container   nginx: the compiled Angular app + proxy for /api and the WebSocket   (port 8080)
                      |
                      v
                 backend container    Spring Boot, never published to the internet                          (port 8080, internal)
                      |  JDBC
                      v
                 PostgreSQL 16        container with a volume, or a managed database
```

* **One public address, one origin.** The browser talks only to the nginx container. Cookies are first-party and
  `SameSite=Lax`, no CORS is involved and the CSRF protection works as designed.
* **TLS must end in front of the nginx container.** The backend's cookies are `Secure` in the `prod` profile, so without HTTPS
  nobody can stay signed in.
* The only stateful part is **PostgreSQL** (tickets, users, sessions, audit log, settings). The containers can be rebuilt at any time.
* Attachments and an AI provider adapter are not part of this release ([status.md](status.md)), so there is no file storage and no
  outbound call except SMTP (if configured).

The frontend is built to call a **relative** `/api/v1`. Hosting the Angular files on a different site than the API (for example
a static host plus an API elsewhere) is therefore not supported as shipped; it would need an API base URL in the frontend plus
cross-site cookies (see section 8).

## 2. Checklist before going live

- [ ] A domain name whose DNS `A`/`AAAA` record points to the server.
- [ ] `OPSDESK_PROFILE=prod` (never `dev` on a public server: Swagger would be open and cookies not `Secure`).
- [ ] `OPSDESK_DB_PASSWORD` is long and random; `.env` is readable only by the deploy user (`chmod 600 .env`) and is **not** in Git.
- [ ] `OPSDESK_PUBLIC_URL` and `OPSDESK_CORS_ALLOWED_ORIGINS` are the exact `https://` address people will type, without a trailing slash.
- [ ] No `OPSDESK_SEED_PASSWORD` in `.env` (the `prod` profile ignores it anyway: it never creates demo data).
- [ ] First administrator created through `OPSDESK_BOOTSTRAP_ADMIN_*`, password changed at first sign-in, variables removed again.
- [ ] HTTPS works and `http://` redirects to it; only ports 80 and 443 are open to the internet (not 8080, not 5432).
- [ ] A backup job exists **and a restore has been tested** (section 7).
- [ ] SMTP configured, or you accept that e-mail notifications are only recorded (`LOG_ONLY`) and the in-app ones work.
- [ ] You changed every password that appears in this repository's docs examples. (The `prod` profile and the compose file have no
  default password: without `OPSDESK_DB_PASSWORD` nothing starts. Only the `dev` profile falls back to the database password
  `opsdesk`, for a throw-away local database.)

## 3. Configuration reference

Everything is configured through environment variables. With Docker Compose they come from the `.env` file next to
`docker-compose.yml` (copy `.env.example`); compose passes the ones listed in the `backend` service on to the container.
Format rules for `.env`: `NAME=value`, no quotes, no spaces around `=`, no `$`, backslash or `#` inside values. Generate secrets
with `openssl rand -hex 24`: hexadecimal text never contains a character that needs escaping.

| Variable | Default | Production value / meaning |
|---|---|---|
| `OPSDESK_PROFILE` | `prod` in compose (`dev` in `.env.example`) | **`prod`**: secure cookies, HSTS, JSON logs, no Swagger, never seeds. |
| `OPSDESK_DB_NAME`, `OPSDESK_DB_USER` | `opsdesk` | Database and role created by the `db` container. |
| `OPSDESK_DB_PASSWORD` | none, **required** | Long random password. Compose refuses to start without it. The volume keeps the password it was created with. |
| `OPSDESK_DB_PORT` | `5432` | Host port of the database, published on `127.0.0.1` only. |
| `OPSDESK_PUBLIC_URL` | `http://localhost:8080` | **Set.** The address in links inside e-mails, e.g. `https://help.example.com`. |
| `OPSDESK_CORS_ALLOWED_ORIGINS` | `http://localhost:8080` | **Set** to the same exact origin. Also the allow-list of the WebSocket handshake. No wildcards (the backend refuses to start with one). |
| `OPSDESK_HTTP_PORT`, `OPSDESK_HTTP_BIND` | `8080`, `127.0.0.1` | Where the nginx container is published. Keep the loopback bind when the proxy runs on the same machine. |
| `OPSDESK_SESSION_TIMEOUT` | `8h` | Idle time before a session expires (`30m`, `8h`, `1d`). |
| `OPSDESK_COOKIE_SAMESITE` | `lax` | Keep `lax` for a single origin. |
| `OPSDESK_LOGIN_MAX_FAILURES`, `OPSDESK_LOGIN_WINDOW` | `5`, `15m` | Failed sign-ins per account within the window before it is slowed down (per address: four times as many). |
| `OPSDESK_BOOTSTRAP_ADMIN_EMAIL`, `_PASSWORD`, `_NAME` | empty | Creates the first administrator on an empty system; see section 4. Set both e-mail and password or neither. |
| `OPSDESK_SMTP_HOST`, `_PORT`, `_USER`, `_PASSWORD`, `OPSDESK_MAIL_FROM` | empty, `587`, ..., `no-reply@opsdesk.local` | Outgoing e-mail (STARTTLS, authentication on). Empty host = no e-mail, notifications are recorded as `LOG_ONLY`. |
| `OPSDESK_AI_PROVIDER`, `_BASE_URL`, `_API_KEY`, `_MODEL`, `_TIMEOUT` | `none` | Read by the backend only; never sent to a browser. This release has no provider adapter yet ([ai-architecture.md](ai-architecture.md)). |
| `OPSDESK_SEED_PASSWORD` | empty | Development only. Ignored (with an error in the log) under `prod`. |

Settings the backend understands but compose does not forward (add them under `backend: environment:` in
`docker-compose.yml` if you need them): `PORT` (8080), `OPSDESK_DB_POOL_MAX` (10), `OPSDESK_DB_POOL_MIN_IDLE` (2),
`OPSDESK_FORWARD_HEADERS` (`native` under `prod`), `OPSDESK_COOKIE_SECURE` (`true` under `prod`), `OPSDESK_HSTS_ENABLED` (`true`
under `prod`), `OPSDESK_SMTP_AUTH`, `OPSDESK_SMTP_STARTTLS`. The `OPSDESK_STORAGE_*` and `OPSDESK_S3_*` settings belong to the
attachment feature that is not implemented yet and have no effect.

Secrets (database password, SMTP password, AI key, bootstrap password) live **only** in `.env` on the server or in your platform's
secret store. They are never baked into an image: `.dockerignore` keeps `.env` out of the build context, and the frontend image
contains no configuration at all.

## 4. First start and the first administrator

An empty production system has no users. The backend creates the first administrator from two variables, **once**, when no
active administrator exists:

```
OPSDESK_BOOTSTRAP_ADMIN_EMAIL=you@example.com
OPSDESK_BOOTSTRAP_ADMIN_PASSWORD=<a temporary password, 10+ characters, a letter and a digit, not part of your e-mail>
OPSDESK_BOOTSTRAP_ADMIN_NAME=Your Name
```

1. Start the stack (section 5). The backend log says `Bootstrap administrator you@example.com created`.
2. Sign in. The account is flagged **must change password**, so you are asked for a new one immediately.
3. **Remove `OPSDESK_BOOTSTRAP_ADMIN_PASSWORD` from `.env`** and run `docker compose up -d` again. It is not needed any more.
4. Create the real accounts, teams and categories under *Admin*. Roles and permissions: [permission-matrix.md](permission-matrix.md).

If the values break the password rules or the e-mail is invalid, the backend **refuses to start** and the log names the setting
(never its value). If an account with that e-mail already exists, nothing is changed and a warning explains why.

## 5. Option A: one server with Docker Compose and Caddy (recommended)

A small virtual server (any provider; Ubuntu 24.04 LTS is assumed below) is the simplest and most predictable way to run this
three-container stack. Caddy provides HTTPS with automatically issued and renewed certificates. **Sizing:** the JVM, PostgreSQL
and nginx together are happiest with 2 GB of RAM; this was not measured here, so watch `docker stats` after the first day.

### 5.1 Prepare the server

1. Point your domain's DNS record to the server's IP address and wait until `nslookup help.example.com` shows it.
2. Install Docker Engine with the Compose plugin following Docker's official instructions for your distribution
   (https://docs.docker.com/engine/install/ubuntu/). Docker's convenience script (`curl -fsSL https://get.docker.com | sudo sh`)
   is the quick route; read what you pipe into a shell.
3. Create a non-root deploy user in the `docker` group, log in as that user, and use SSH keys only (disable password login).
4. Firewall: allow SSH, 80 and 443 and nothing else, e.g. `sudo ufw allow OpenSSH && sudo ufw allow 80,443/tcp &&
   sudo ufw enable`. Docker publishes container ports around `ufw`, which is exactly why the compose file binds the database
   and the web container to `127.0.0.1`: do not change those bindings.

### 5.2 Get the code and configure it

```bash
git clone https://github.com/<you>/opsdesk-ai.git /opt/opsdesk      # or upload and unzip OpsDesk-AI.zip there
cd /opt/opsdesk
cp .env.example .env && chmod 600 .env
nano .env
```

Set at least:

```
OPSDESK_PROFILE=prod
OPSDESK_DB_PASSWORD=<openssl rand -hex 24>
OPSDESK_PUBLIC_URL=https://help.example.com
OPSDESK_CORS_ALLOWED_ORIGINS=https://help.example.com
OPSDESK_BOOTSTRAP_ADMIN_EMAIL=you@example.com
OPSDESK_BOOTSTRAP_ADMIN_PASSWORD=<temporary password, section 4>
OPSDESK_DOMAIN=help.example.com
COMPOSE_FILE=docker-compose.yml:docker-compose.caddy.yml
```

Leave `OPSDESK_SEED_PASSWORD` empty. (`OPSDESK_DOMAIN` and `COMPOSE_FILE` are read by Docker Compose and Caddy only;
the backend ignores them.)

### 5.3 Add Caddy

Create two files next to `docker-compose.yml` on the server. They are deployment-specific, so they are not part of the repository.

`docker-compose.caddy.yml`

```yaml
services:
  caddy:
    image: caddy:2-alpine
    restart: unless-stopped
    depends_on:
      frontend:
        condition: service_healthy
    environment:
      OPSDESK_DOMAIN: ${OPSDESK_DOMAIN:?Set OPSDESK_DOMAIN in .env, e.g. help.example.com}
    ports:
      - "80:80"
      - "443:443"
      - "443:443/udp"
    volumes:
      - ./Caddyfile:/etc/caddy/Caddyfile:ro
      - caddy-data:/data        # the certificates: keep this volume
      - caddy-config:/config

volumes:
  caddy-data:
  caddy-config:
```

`Caddyfile`

```
{$OPSDESK_DOMAIN} {
	encode zstd gzip
	reverse_proxy frontend:8080
}
```

Caddy obtains a certificate for the domain on its own (ports 80 and 443 must reach it), redirects `http` to `https`, proxies
WebSocket connections without extra settings and passes `X-Forwarded-For` / `X-Forwarded-Proto` to nginx. The nginx
configuration trusts those two headers **only from private network addresses** (which is what the Caddy container is), so
the backend sees the visitor's real address and scheme. That matters: sign-in throttling counts failures per address, and
without it everybody behind the proxy would share one counter. If your TLS proxy reaches nginx from a *public* address, add that
address to the `geo` block and to the `set_real_ip_from` lines in `infrastructure/nginx/default.conf` and rebuild.

### 5.4 Start

```bash
docker compose up -d --build        # builds both images (5-10 minutes the first time) and starts four containers
docker compose ps                   # db, backend, frontend: healthy;  caddy: running
docker compose logs -f backend      # one JSON object per line; wait for "Started OpsDeskApplication" and the bootstrap message
```

Then follow section 4 (sign in, change the password, remove the bootstrap password, `docker compose up -d`).

## 6. Smoke test after every deployment

From any computer:

```bash
curl -sI http://help.example.com | head -3                       # 301/308 redirect to https
curl -fsS https://help.example.com/healthz                       # ok   (nginx is alive)
curl -fsS https://help.example.com/api/v1/meta/config            # JSON: password rules, limits ... (backend and database are alive)
curl -sI  https://help.example.com/api/v1/meta/config | grep -i -E "strict-transport|content-security|x-content-type"
```

Then in a browser: sign in, open a ticket, and check that the bell icon updates when a colleague comments (that proves the
WebSocket passes through both proxies). On the server: `docker compose ps` shows everything healthy, and
`docker compose logs backend | grep -i -E "error|warn"` is empty or explainable. Also confirm what must **not** work:
`https://help.example.com/swagger-ui.html` shows the application, not Swagger; `http://<server-ip>:8080` and `<server-ip>:5432`
are unreachable from outside.

## 7. Operating it

### Logs and health

* `docker compose logs -f backend` (one ECS JSON object per line). Lines written while a request is handled carry its
  `correlationId`, which every API response returns in the `X-Correlation-Id` header (visible in the browser's network tab) and
  error bodies repeat: search the logs for it. `docker compose logs -f frontend` is the nginx access log.
* Container health checks: nginx `/healthz`, backend `/actuator/health/readiness` (inside the container). The admin page
  *System status* shows the database, the background jobs (last run, last error) and the AI state.
* Only `health` and `info` actuator endpoints exist, and nginx does not forward `/actuator` to the internet.

### Backups

The database is the only state, so the backup is a `pg_dump`. Custom format (`-Fc`) is compressed and restores selectively.

```bash
# /opt/opsdesk/backup.sh   (chmod +x)
#!/bin/sh
set -eu
cd /opt/opsdesk
mkdir -p /var/backups/opsdesk
docker compose exec -T db sh -c 'pg_dump -U "$POSTGRES_USER" -d "$POSTGRES_DB" -Fc' \
  > "/var/backups/opsdesk/opsdesk-$(date +%F-%H%M).dump"
find /var/backups/opsdesk -name 'opsdesk-*.dump' -mtime +14 -delete
```

Run it nightly from cron (`crontab -e`): `15 2 * * * /opt/opsdesk/backup.sh`. Then:

1. **Copy the dumps off the server** (object storage, another machine). A backup on the same disk dies with the disk.
2. Dumps contain personal data and password hashes: encrypt them (`age`, `gpg`) before they leave the server, and limit who can read them.
3. **Test a restore** now and then, into a scratch database, never over the live one first:

```bash
docker compose exec -T db sh -c 'createdb -U "$POSTGRES_USER" restore_test'
docker compose exec -T db sh -c 'pg_restore -U "$POSTGRES_USER" -d restore_test --no-owner' < /var/backups/opsdesk/opsdesk-2026-11-22-0215.dump
docker compose exec db sh -c 'psql -U "$POSTGRES_USER" -d restore_test -c "SELECT count(*) FROM tickets"'
docker compose exec -T db sh -c 'dropdb -U "$POSTGRES_USER" restore_test'
```

To restore for real after a disaster: stop the backend (`docker compose stop backend frontend`), restore into a freshly created
empty database, start the stack again. Managed PostgreSQL services (point-in-time recovery, snapshots) replace this script;
keep the same discipline of testing a restore.

### Database migrations and upgrades

The schema is owned by **Flyway**: the migrations in `backend/src/main/resources/db/migration` (`V1`, `V2`, ...) run
automatically, in order, when the backend starts, and each one runs exactly once (Flyway records it in
`flyway_schema_history` and checks that applied migrations were not edited). Hibernate only validates that the entities fit the
schema, so a mismatch stops the start-up instead of corrupting data. Several backend instances starting together are safe: Flyway
takes a lock.

The upgrade routine, every time:

1. **Back up** (run `backup.sh`) and make sure the dump exists. Flyway has no automatic undo: the way back from a bad migration is
   *restore the backup and deploy the previous version*.
2. Read what the new release changes: new migrations (`git log -- backend/src/main/resources/db/migration`) and the release notes.
3. `git pull` (or upload the new version), `docker compose build`, `docker compose up -d`. Containers are replaced one by one;
   expect a short interruption while the backend starts (nginx answers `503` JSON meanwhile, so the app shows an error message
   with a Retry button).
4. Run the smoke test (section 6) and read `docker compose logs backend` for `Migrating schema` / errors.

Rules for writing migrations (they keep an upgrade safe even for people who are signed in while it happens):

* **Never edit a migration that has run anywhere that matters**; add `V3__...`. Use descriptive names.
* **Expand, then contract.** Release N adds the new column/table and code that works with both shapes; release N+1 removes the old
  one. Do not rename or drop a column in the same release that stops using it.
* New `NOT NULL` columns get a default (or are backfilled in the same migration) so existing rows remain valid.
* Rehearse on a copy: restore last night's dump into a scratch database, point a backend at it (`OPSDESK_DB_URL`), let Flyway
  migrate it, and look at the result before the real upgrade.
* Large data changes belong in their own migration, off-peak, with a backup right before.

### Updating dependencies and the base images

Dependabot (`.github/dependabot.yml`) opens pull requests for Maven, npm, GitHub Actions and Docker base images. CI must be green
before merging. Rebuild with `docker compose build --pull` regularly to pick up OS-level security fixes in the base images, and
read the release notes of the major upgrades (Spring Boot, Angular) before taking them.

### Scaling and limits

Run **one backend instance**. Several instances would work for requests and the background jobs (they use a database lock,
so a job runs on one instance at a time), but two pieces of state are per instance: the sign-in throttling counters and the
WebSocket pushes (a browser connected to another instance receives an update at its next refresh). A shared limiter and a message
broker are the upgrade path, described in [security.md](security.md) and [notifications.md](notifications.md). nginx is
stateless; the database is the part to size up first.

## 8. Cookies, CORS, CSRF and HTTPS in detail

| Topic | How it works here | What you configure |
|---|---|---|
| Session | An opaque id in the cookie `OPSDESK_SESSION` (`HttpOnly`, `Secure` under `prod`, `SameSite=Lax`); the session itself lives in PostgreSQL (Spring Session JDBC), so a backend restart signs nobody out. | `OPSDESK_SESSION_TIMEOUT` |
| CSRF | A second cookie `XSRF-TOKEN` (readable by the app) must be echoed in the header `X-XSRF-TOKEN` on every unsafe request; the frontend does it automatically. | nothing |
| CORS | Not needed for a single origin. The allow-list is exact origins only, with credentials; wildcards stop the application from starting. The same list guards the WebSocket handshake. | `OPSDESK_CORS_ALLOWED_ORIGINS` |
| HSTS | `Strict-Transport-Security` (1 year, includeSubDomains) is sent under `prod` on the API responses. Think before enabling HTTPS-only for a domain whose *other* subdomains still use plain http. | `OPSDESK_HSTS_ENABLED` |
| Proxy headers | nginx forwards the visitor's address and scheme from a trusted private-network proxy and ignores them from anyone else; the backend (`prod`) honours them from nginx. | section 5.3 |
| Content-Security-Policy | Strict, set by nginx for the app (no inline scripts, `connect-src 'self'` plus the same host for `ws`/`wss`) and `default-src 'none'` for API responses. | nothing |

**Cross-site hosting (not supported as shipped).** If you ever host the Angular files on a different *site* than the API, you
need: an API base URL in the frontend (it calls relative `/api/v1` today), `OPSDESK_CORS_ALLOWED_ORIGINS` set to the exact
frontend origin, `OPSDESK_COOKIE_SAMESITE=none` (which requires HTTPS on both sides) and acceptance that browsers increasingly block
third-party cookies. Putting both behind one domain (a reverse proxy that routes `/api` to the backend) avoids all of that, which
is why the shipped design does exactly this.

## 9. Option B: other platforms

Any platform that runs containers and gives you HTTPS can host this, with one constraint to respect: **the nginx image reaches the
backend as `http://backend:8080`** (a Docker network name, `set $backend_upstream` in `infrastructure/nginx/default.conf`), with
Docker's DNS resolver (`127.0.0.11`). That works wherever the three services share a Docker/Compose network, and needs a small
edit anywhere else:

* **Any Docker host with Compose (a VM, a bare-metal server, a PaaS that runs Compose files)**: the same as Option A; replace
  Caddy by the platform's HTTPS if it provides one and keep the web container private.
* **Separate managed services (web service + backend service + managed PostgreSQL)**: set the backend's `OPSDESK_DB_URL`
  (`jdbc:postgresql://<host>:5432/<db>?sslmode=require`), `OPSDESK_DB_USER` and `OPSDESK_DB_PASSWORD` as the platform's secrets,
  `OPSDESK_PROFILE=prod`, `OPSDESK_PUBLIC_URL` and `OPSDESK_CORS_ALLOWED_ORIGINS`; edit `set $backend_upstream` (and `resolver`)
  in `default.conf` to the backend's internal address; and extend `set_real_ip_from`/`geo` if the platform's load balancer connects
  from non-private addresses. Check that the platform's HTTP proxy supports WebSocket upgrades and long-lived connections.
* **Managed PostgreSQL**: any PostgreSQL 16 works (the schema is plain SQL, no extensions). Use TLS (`sslmode=require`), a
  dedicated role that owns only this database, and the provider's backups.

These paths are described, not tested.

## 10. CI/CD

`.github/workflows/ci.yml` runs on every push to `main` and on pull requests: the backend (`mvnw verify`: unit + integration tests),
the frontend (unit tests + production build with size budgets) and an end-to-end job that builds the three containers, starts
them with a throw-away random `.env` and runs the Playwright suite against them. It deploys nothing and holds no secrets.

Continuous **deployment** is a deliberate separate step, because it needs your server's credentials. A safe shape:

1. A `deploy` job that `needs: [backend, frontend, e2e]`, runs only on `main`, and uses a protected GitHub **Environment**
   (`production`) with required reviewers.
2. Secrets in that environment only: `DEPLOY_HOST`, `DEPLOY_USER`, `DEPLOY_SSH_KEY` (a key that can only log in as the deploy user)
   and the host key for verification.
3. The job connects over SSH and runs the upgrade routine of section 7: `cd /opt/opsdesk && ./backup.sh && git pull --ff-only &&
   docker compose up -d --build && ./smoke-test.sh`.
4. Better still once you outgrow that: build and push images to a registry (`ghcr.io`) in CI, tag them with the commit, and have the
   server `docker compose pull && docker compose up -d`, so the server never compiles anything. Secrets still stay on the server.

Never put `.env` contents into the repository or into workflow logs; the CI workflow already masks its throw-away password.

## 11. When something goes wrong

| Symptom | Check |
|---|---|
| Browser shows the "temporarily unavailable" message | `docker compose ps`; the backend is starting or crashed: `docker compose logs --tail=200 backend`. |
| Sign-in loops back to the login page | The page is opened over plain `http`, or the profile is not `prod`/the proxy does not send HTTPS: check `OPSDESK_PUBLIC_URL`, the cookie in the browser tools (`Secure` needs `https://`), and that you use the `https://` address. |
| Sign-in works but live updates do not | WebSocket blocked: your proxy must pass upgrades, and `OPSDESK_CORS_ALLOWED_ORIGINS` must equal the browser's address exactly (scheme + host + port). |
| Everybody gets `429 Too many failed sign-in attempts` | The real client address does not reach the backend (all visitors count as one): see section 5.3, and check the proxy sends `X-Forwarded-For`. |
| Backend exits at start with `OPSDESK_...` in the message | The message names the invalid setting (never its value): fix `.env`, `docker compose up -d`. |
| `Flyway ... Validate failed` | A migration that already ran was edited, or the database belongs to another version. Restore the backup, or deploy the matching version. Never `flyway repair` on production without a backup. |
| Certificates not issued | DNS does not point to the server yet, ports 80/443 blocked, or rate limits of the certificate authority: `docker compose logs caddy`. |
