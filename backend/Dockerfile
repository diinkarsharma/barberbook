# syntax=docker/dockerfile:1

# ---------- Stage 1: build the jar (JDK + Maven wrapper) ----------
FROM eclipse-temurin:21-jdk-alpine AS build
WORKDIR /src

# Copy only the build files first: this layer (all dependencies downloaded) is reused by Docker
# until pom.xml changes, so code-only changes rebuild in seconds.
COPY mvnw pom.xml ./
COPY .mvn/ .mvn/
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -q dependency:go-offline

COPY src/ src/
# Tests need Docker (Testcontainers), which isn't available inside an image build; run ./mvnw verify outside.
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -q package -DskipTests \
    && cp target/barberbook-backend-*.jar /src/app.jar

# ---------- Stage 2: run (JRE only, non-root) ----------
FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S app && adduser -S -G app app
WORKDIR /app
COPY --from=build /src/app.jar app.jar
USER app

# Inside the container the app must listen on all of the container's interfaces so Docker can forward to it.
# Who can reach it from outside is decided by the "ports:" line in docker-compose.yml (127.0.0.1 only).
ENV SERVER_ADDRESS=0.0.0.0
EXPOSE 8080

# Use up to 75% of the container's memory limit for the heap, instead of a fixed size.
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
