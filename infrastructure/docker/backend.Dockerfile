# syntax=docker/dockerfile:1
# OpsDesk AI backend image. Build context: the repository root (see docker-compose.yml).
#   docker build -f infrastructure/docker/backend.Dockerfile -t opsdesk/backend:local .

# ---- 1. build the executable jar --------------------------------------------------------------------
FROM maven:3.10.2-eclipse-temurin-27 AS build
WORKDIR /workspace
COPY backend/pom.xml ./
COPY backend/src ./src
# Tests run in CI (and with "mvn verify" on your machine); the image build only packages.
# The cache mount keeps downloaded dependencies between builds (BuildKit, the default in current Docker).
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -ntp -DskipTests package \
 && mv target/opsdesk-backend-*.jar target/app.jar

# ---- 2. run it on a small JRE as an unprivileged user ----------------------------------------------------
FROM eclipse-temurin:21-jre-alpine AS runtime
RUN addgroup -S opsdesk && adduser -S -G opsdesk -h /app opsdesk
WORKDIR /app
COPY --from=build --chown=opsdesk:opsdesk /workspace/target/app.jar app.jar
USER opsdesk
EXPOSE 8080
# Container-aware heap, and restart (by the orchestrator) instead of limping on after an OutOfMemoryError.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-XX:+ExitOnOutOfMemoryError", "-jar", "/app/app.jar"]
