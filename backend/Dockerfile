# Build stage: official Maven image with Eclipse Temurin Java 21.
# Using a pre-installed Maven avoids the Maven Wrapper's runtime
# distribution download, which can fail in restricted build
# environments (e.g. Render).
FROM maven:3.9-eclipse-temurin-21 AS build

WORKDIR /app

# Copy the project and build the executable JAR.
COPY . .
RUN mvn -B clean package -DskipTests

# Runtime stage: slim Java 21 runtime image.
FROM eclipse-temurin:21-jre

WORKDIR /app

COPY --from=build /app/target/cinepass-0.0.1-SNAPSHOT.jar app.jar

EXPOSE 8080

CMD ["sh", "-c", "exec java -jar app.jar"]
