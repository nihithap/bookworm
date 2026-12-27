# syntax=docker/dockerfile:1

# ---- build: compile and package bookworm-app with the modules it needs ----
FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /workspace
COPY . .
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -q -pl bookworm-app -am package -DskipTests -Djacoco.skip=true

# ---- ADOT Java agent for X-Ray tracing. Attached only when JAVA_OPTS carries -javaagent (set on AWS). ----
FROM alpine:3.20 AS adot
ARG ADOT_VERSION=2.33.0
ARG ADOT_SHA256=c46fbaabf77d87c73e434ae00e671ef12d1f7a8be26bed7c5870fe97aa403292
RUN wget -q -O /aws-opentelemetry-agent.jar "https://github.com/aws-observability/aws-otel-java-instrumentation/releases/download/v${ADOT_VERSION}/aws-opentelemetry-agent.jar" \
 && echo "${ADOT_SHA256}  /aws-opentelemetry-agent.jar" | sha256sum -c -

# ---- run: JRE only, non-root ----
FROM eclipse-temurin:21-jre-alpine
RUN addgroup -S bookworm && adduser -S bookworm -G bookworm
WORKDIR /app
COPY --from=build /workspace/bookworm-app/target/bookworm-app-*.jar app.jar
COPY --from=adot /aws-opentelemetry-agent.jar /opt/aws-opentelemetry-agent.jar
USER bookworm

ENV JAVA_OPTS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
EXPOSE 8080

# Ready once Flyway has migrated the schema and the database answers.
HEALTHCHECK --interval=15s --timeout=5s --start-period=60s --retries=5 \
    CMD wget -qO- http://localhost:8080/actuator/health/readiness || exit 1

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
