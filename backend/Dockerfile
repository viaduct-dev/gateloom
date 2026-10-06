# Multi-stage Dockerfile for Viaduct/Ktor backend with CRaC support
# Docker context is project root (.) to access schema/migrations
#
# Uses Azul Zulu with CRaC (Coordinated Restore at Checkpoint) to capture
# Viaduct schema compilation and Koin service initialization at runtime.
# On Render, the checkpoint is stored on a persistent disk so it is created
# on the same class of host that restores it.
#
# Build stages:
#   1. builder    – Gradle build + Flyway migrations (migrations run here, not at runtime)
#   2. runtime    – Creates or restores the checkpoint at container startup

# ── Stage: Flyway (copy CLI from official image) ─────────────────────────────
FROM flyway/flyway:12 AS flyway-dist

# ── Stage 1: Build the application ──────────────────────────────────────
FROM azul/zulu-openjdk:21 AS builder

WORKDIR /app


# Copy Gradle wrapper and build files first (for better layer caching)
COPY backend/gradlew gradlew
COPY backend/gradle/ gradle/
COPY backend/build.gradle.kts build.gradle.kts
COPY backend/settings.gradle.kts settings.gradle.kts
COPY backend/gradle.properties gradle.properties

# Preserve the pinned Viaduct engine; pg-persistence resolves from Maven Central snapshots.
COPY backend/vendor/ vendor/
RUN cd vendor && sha256sum -c SHA256SUMS

# Make gradlew executable
RUN chmod +x gradlew

# Download dependencies (cached layer)
RUN ./gradlew dependencies --no-daemon || true

# Copy source code (includes src/main/viaduct/ schema files)
COPY backend/src/ src/

# Copy schema/migrations — bundled into the JAR as classpath resources by Gradle.
# rootProject.projectDir.parentFile inside Docker resolves to /schema (WORKDIR=/app -> parent=/).
COPY schema/ /schema/

# Build the application distribution
RUN ./gradlew installDist --no-daemon -x test

# Stage migrations and Flyway configs where the runner expects them
RUN mkdir -p /app/migrations && cp -r /schema/migrations/* /app/migrations/
RUN mkdir -p /app/flyway    && cp -r /schema/flyway/*      /app/flyway/
COPY backend/scripts/run-migrations.sh /app/scripts/run-migrations.sh
RUN chmod +x /app/scripts/run-migrations.sh

# Install Flyway and run migrations at build time.
# DATABASE_URL must be set as a Docker build environment variable in Render
# (Dashboard → Service → Environment → Add Build Env Var).
COPY --from=flyway-dist /flyway /opt/flyway
ARG DATABASE_URL=""
RUN FLYWAY_HOME=/opt/flyway FLYWAY_CONF_DIR=/app/flyway MIGRATIONS_DIR=/app/migrations /app/scripts/run-migrations.sh

# ── Stage 2: Runtime (checkpoint is stored on Render's persistent disk) ──
FROM azul/zulu-openjdk:21-jdk-crac

WORKDIR /app

# Install Pulumi CLI
RUN apt-get update && apt-get install -y --no-install-recommends \
    ca-certificates \
    curl \
    && curl -fsSL https://get.pulumi.com | sh \
    && mv /root/.pulumi/bin/pulumi /usr/bin/pulumi \
    && rm -rf /var/lib/apt/lists/*

# Copy the full application distribution (needed for classpath jars)
COPY --from=builder /app/build/install/viaduct-backend/ /app/

# The entrypoint creates or restores /var/data/crac/checkpoint at runtime.
COPY backend/scripts/entrypoint.sh /app/scripts/entrypoint.sh
RUN chmod +x /app/scripts/entrypoint.sh

# Render injects PORT=10000 at runtime; the app reads it after CRaC restore.
EXPOSE 10000

ENTRYPOINT ["/app/scripts/entrypoint.sh"]
CMD []
