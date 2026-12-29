# syntax=docker/dockerfile:1
# OpsDesk AI web image: the built Angular app served by nginx, which also proxies /api (and the WebSocket) to the
# backend. Build context: the repository root (see docker-compose.yml).
#   docker build -f infrastructure/docker/frontend.Dockerfile -t opsdesk/frontend:local .

# ---- 1. build the Angular app ---------------------------------------------------------------------------
FROM node:26-alpine AS build
WORKDIR /workspace
ENV NG_CLI_ANALYTICS=false
COPY frontend/package.json frontend/package-lock.json ./
RUN --mount=type=cache,target=/root/.npm npm ci --no-audit --no-fund
COPY frontend/ ./
RUN npm run build -- --configuration production

# ---- 2. serve it with nginx (unprivileged image: runs as a normal user and listens on 8080) ----------------
FROM nginxinc/nginx-unprivileged:stable-alpine AS runtime
COPY infrastructure/nginx/default.conf /etc/nginx/conf.d/default.conf
COPY infrastructure/nginx/security-headers.conf /etc/nginx/snippets/security-headers.conf
COPY --from=build /workspace/dist/opsdesk-frontend/browser /usr/share/nginx/html
EXPOSE 8080
