# Build stage: official Maven image with Eclipse Temurin Java 21.
# A settings.xml mirroring Maven Central via Google's Maven Central mirror
# avoids per-IP rate limiting (HTTP 429) on Maven Central in shared build
# environments such as Render.
FROM maven:3.9-eclipse-temurin-21 AS build

WORKDIR /app

# Configure Maven mirror before any dependency resolution.
COPY .mvn/settings.xml /root/.m2/settings.xml

# Cache dependency resolution in its own layer so source changes do not
# trigger re-downloads of dependencies (and avoid repeated Maven Central
# requests that can be rate-limited).
COPY pom.xml .
RUN mvn -B -s /root/.m2/settings.xml dependency:go-offline

# Copy the application source and build the executable JAR.
COPY . .
RUN mvn -B -s /root/.m2/settings.xml clean package -DskipTests

# Runtime stage: slim Java 21 runtime image.
FROM eclipse-temurin:21-jre

# MySQL client binaries are required by the migration runner and the read-only
# pre-deploy schema gate. Install the genuine MySQL client: Ubuntu's
# default-mysql-client is MariaDB, whose client rejects the --ssl-mode=REQUIRED
# option these scripts use and would abort every protected deploy. The runtime
# base currently resolves to Ubuntu 26.04, where the versioned mysql-client-8.0
# package no longer exists; the versionless mysql-client package provides the
# genuine MySQL 8.4 client these scripts require.
RUN apt-get update \
    && apt-get install -y --no-install-recommends mysql-client \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /app

COPY --from=build /app/target/cinepass-0.0.1-SNAPSHOT.jar app.jar

# The one-off Render migration job uses this same image and executes
# scripts/run-migrations.sh. The script resolves MIGRATIONS_DIR relative to
# its own location, so scripts/ and database/migrations/ must be present in
# the runtime image, not only in the build stage.
COPY --from=build /app/scripts ./scripts
COPY --from=build /app/database/migrations ./database/migrations
COPY --from=build /app/database/migration-validation ./database/migration-validation

# Normalise line endings and file mode: the build context can originate on
# Windows, where a CRLF checkout would make bash reject `set -o pipefail` and
# abort every migration.
RUN find ./scripts -name '*.sh' -exec sed -i 's/\r$//' {} + \
    && chmod 755 ./scripts/run-migrations.sh

EXPOSE 8080

CMD ["sh", "-c", "exec java -jar app.jar"]
