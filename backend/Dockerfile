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

# mysql client is required by scripts/run-migrations.sh in the migration job.
RUN apt-get update \
    && apt-get install -y --no-install-recommends default-mysql-client \
    && rm -rf /var/lib/apt/lists/*

WORKDIR /app

COPY --from=build /app/target/cinepass-0.0.1-SNAPSHOT.jar app.jar

EXPOSE 8080

CMD ["sh", "-c", "exec java -jar app.jar"]
