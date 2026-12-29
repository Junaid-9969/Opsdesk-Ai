# Third-party software

OpsDesk AI is built on open-source components. This list names the **direct** dependencies and their licences as declared by the
projects. It is not a legal review, and it does not list transitive dependencies (they are many, and Maven and npm resolve them
at build time). Generate a complete inventory from the lock files when you need one (see the end of this file).

## Backend (Maven, `backend/pom.xml`)

| Component | Licence |
|---|---|
| Spring Boot starters: web MVC, security, validation, data JPA, WebSocket, actuator, session JDBC, mail, Flyway | Apache-2.0 |
| Flyway (Community) with the PostgreSQL module | Apache-2.0 |
| PostgreSQL JDBC driver (`org.postgresql:postgresql`) | BSD-2-Clause |
| springdoc-openapi (with the Swagger UI it bundles) | Apache-2.0 |
| *Test scope:* Spring Boot test starters, AssertJ | Apache-2.0 |
| *Test scope:* Testcontainers, Mockito | MIT |
| *Test scope:* JUnit | EPL-2.0 |

Versions are those of the Spring Boot 4.1.2 dependency management, except springdoc (3.1.1).

## Frontend (npm, `frontend/package.json`)

Runtime (shipped to the browser):

| Package | Version | Licence |
|---|---|---|
| `@angular/core`, `common`, `compiler`, `forms`, `platform-browser`, `router` | 22.2.x | MIT |
| `@angular/material`, `@angular/cdk` | 22.2.7 | MIT |
| `rxjs` | 7.8.2 | Apache-2.0 |
| `tslib` | 2.8.1 | 0BSD |
| `@fontsource-variable/inter` (the Inter typeface) | 5.3.0 | SIL Open Font License 1.1 |
| `@fontsource-variable/material-symbols-outlined` (Material Symbols icon font) | 5.3.9 | SIL Open Font License 1.1 |

Fonts: Inter is copyright 2016 The Inter Project Authors (<https://github.com/rsms/inter>); the Material Symbols font is
copyright Google Inc. Both are distributed by their Fontsource packages under the SIL Open Font License 1.1
(<https://openfontlicense.org>); the full text is in the `LICENSE` file of each package under
`frontend/node_modules/@fontsource-variable/`. The font files are served unchanged from this application.

Build and test only (not shipped):

| Package | Version | Licence |
|---|---|---|
| `@angular/cli`, `@angular/build`, `@angular/compiler-cli` | 22.2.x | MIT |
| `typescript` | 6.0.3 | Apache-2.0 |
| `vitest` | 5.0.5 | MIT |
| `jsdom` | 30.1.3 | MIT |
| `@playwright/test` | 1.63.0 | Apache-2.0 |
| `prettier` | 3.x | MIT |
| `@types/node` | 22.19.1 | MIT |

## Container images (referenced, not redistributed)

`postgres:16-alpine`, `maven:3.9-eclipse-temurin-21`, `eclipse-temurin:21-jre-alpine`, `node:22-alpine`,
`nginxinc/nginx-unprivileged:stable-alpine`, `caddy:2-alpine` (optional, in the deployment guide). They are pulled from their
registries when you build; each carries its own licences.

## A complete inventory

```powershell
cd frontend; npx license-checker --production --summary          # npm packages shipped to browsers
cd backend;  .\mvnw.cmd org.cyclonedx:cyclonedx-maven-plugin:makeBom   # CycloneDX bill of materials of the backend
```

GitHub's dependency graph and Dependabot (`.github/dependabot.yml`) also read both lock files once the repository is pushed.
