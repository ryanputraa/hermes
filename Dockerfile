# Build the Vue app into the backend's static folder, then build one jar that serves both.
FROM node:22-bookworm-slim AS web
WORKDIR /src/frontend
COPY frontend/package.json frontend/package-lock.json ./
RUN npm ci
COPY frontend/ ./
RUN npm run build

FROM eclipse-temurin:21-jdk AS jar
WORKDIR /src/backend
COPY backend/ ./
COPY --from=web /src/backend/src/main/resources/static src/main/resources/static
RUN ./gradlew --no-daemon bootJar -x test

FROM eclipse-temurin:21-jre
RUN useradd --system --home /app hermes && mkdir -p /app/data && chown hermes /app/data
WORKDIR /app
COPY --from=jar /src/backend/build/libs/hermes-*.jar hermes.jar
USER hermes
# The default H2 database lives here (./data relative to /app).
VOLUME /app/data
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "hermes.jar"]
