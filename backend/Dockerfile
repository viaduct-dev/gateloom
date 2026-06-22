# Multi-stage Dockerfile for Viaduct/Ktor backend with CRaC support
# Docker context is project root (.) to access schema/migrations
#
# Uses Azul Zulu with CRaC (Coordinated Restore at Checkpoint) to capture
# Viaduct schema compilation AND Koin service initialization in a checkpoint
# image, enabling near-instant startup on restore.
#
# Build stages:
#   1. builder    – Gradle build (produces installDist output)
#   2. checkpoint – Compiles the Viaduct schema, initializes Koin with all
#                   singletons (services, resolvers, HTTP clients), and writes
#                   a CRaC checkpoint image to /app/cr
#   3. runtime    – Runs DB migrations at container start (using runtime env
#                   vars injected by Render), then restores from checkpoint

# ── Stage 1: Build the application ──────────────────────────────────────
FROM azul/zulu-openjdk:21 AS builder

WORKDIR /app

# Copy Gradle wrapper and build files first (for better layer caching)
COPY backend/gradlew gradlew
COPY backend/gradle/ gradle/
COPY backend/build.gradle.kts build.gradle.kts
COPY backend/settings.gradle.kts settings.gradle.kts
COPY backend/gradle.properties gradle.properties

# Copy buildSrc before dependency resolution — build.gradle.kts imports GenerateSchemaCrudTask from it
COPY backend/buildSrc/ buildSrc/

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

# ── Stage 2: CRaC checkpoint ───────────────────────────────────────────
FROM azul/zulu-openjdk:21-jdk-crac AS checkpoint

WORKDIR /app

# Install Pulumi directly into /usr/bin so it's always on PATH
RUN apt-get update && apt-get install -y --no-install-recommends ca-certificates curl \
    && curl -fsSL https://get.pulumi.com | sh \
    && mv /root/.pulumi/bin/pulumi /usr/bin/pulumi \
    && rm -rf /root/.pulumi /var/lib/apt/lists/*


# Copy the distribution from builder stage
COPY --from=builder /app/build/install/viaduct-backend/ /app/

RUN chmod +x /app/bin/viaduct-backend

# Create the checkpoint directory
RUN mkdir -p /app/cr

# Provide Supabase credentials so the checkpoint captures fully-initialized
# Koin singletons (SupabaseService, AuthService, HttpClient, etc.).
# These are consumed by CracMain during pre-checkpoint init.
# If not provided, the app still checkpoints but with dummy credentials.
ARG SUPABASE_ANON_KEY=""
ARG SUPABASE_PROJECT_ID=""
ARG SUPABASE_URL=""
ARG ALLOWED_ORIGINS=""
ENV SUPABASE_ANON_KEY=$SUPABASE_ANON_KEY
ENV SUPABASE_PROJECT_ID=$SUPABASE_PROJECT_ID
ENV SUPABASE_URL=$SUPABASE_URL
ENV ALLOWED_ORIGINS=$ALLOWED_ORIGINS

# Take a CRaC checkpoint using the Warp engine (no CRIU, no privileges needed).
# The CracMain entry point:
#   1. Compiles the Viaduct GraphQL schema (expensive)
#   2. Initializes Koin with all singletons (services, resolvers, HTTP clients)
#   3. Sees -Dcrac.checkpoint and calls Core.checkpointRestore()
#   4. Warp snapshots the JVM state and the process exits
ENV JAVA_OPTS="-XX:CRaCEngine=warp -XX:CRaCCheckpointTo=/app/cr -Dcrac.checkpoint=true -XX:CPUFeatures=0x21461805ddfbf7,0xfe6 --add-opens java.base/java.lang=ALL-UNNAMED"
# The JVM exits with a non-zero code after a successful checkpoint (SIGKILL/137).
# Verify the checkpoint directory is non-empty to confirm it worked.
RUN /app/bin/viaduct-backend; \
    test "$(ls -A /app/cr)" || { echo "Checkpoint failed: /app/cr is empty"; exit 1; }

# ── Stage 3: Runtime (run migrations at start, then restore from checkpoint) ──
FROM azul/zulu-openjdk:21-jdk-crac

WORKDIR /app

# Install Pulumi CLI into /usr/bin
RUN apt-get update && apt-get install -y --no-install-recommends \
    ca-certificates \
    curl \
    && curl -fsSL https://get.pulumi.com | sh \
    && mv /root/.pulumi/bin/pulumi /usr/bin/pulumi \
    && rm -rf /root/.pulumi /var/lib/apt/lists/*

# Copy the full application distribution (needed for classpath jars)
# Migrations are bundled inside the JAR under migrations/ — no separate copy needed.
COPY --from=builder /app/build/install/viaduct-backend/ /app/

# Copy the CRaC checkpoint image
COPY --from=checkpoint /app/cr/ /app/cr/

# Copy entrypoint that runs migrations (via FlywayMigrate) then restores from checkpoint
COPY backend/scripts/entrypoint.sh /app/scripts/entrypoint.sh
RUN chmod +x /app/scripts/entrypoint.sh

# Render injects PORT=10000 at runtime; the app reads it after CRaC restore.
EXPOSE 10000

# Override any base image ENTRYPOINT so our script runs first.
# The script runs migrations then execs the CRaC restore.
ENTRYPOINT ["/app/scripts/entrypoint.sh"]
CMD []
