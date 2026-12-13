# syntax=docker/dockerfile:1
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /workspace

# Resolve dependencies in their own layer so source changes do not re-download them.
COPY pom.xml .
RUN mvn -B -q dependency:go-offline

COPY src ./src
RUN mvn -B -q -DskipTests package

FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S opspilot && adduser -S opspilot -G opspilot
WORKDIR /app
COPY --from=build /workspace/target/opspilot-api.jar app.jar
COPY docker-entrypoint.sh /app/docker-entrypoint.sh
RUN chmod +x /app/docker-entrypoint.sh

USER opspilot
EXPOSE 8080

ENTRYPOINT ["/app/docker-entrypoint.sh"]
