FROM maven:3.10.0-eclipse-temurin-27 AS build

WORKDIR /workspace

# Build context is the repository root so the reactor can resolve the shared
# contracts module.
COPY pom.xml .
COPY shopstack-shared ./shopstack-shared
COPY shopstack-server ./shopstack-server
RUN mvn -B -f shopstack-shared/pom.xml install -DskipTests \
    && mvn -B -f shopstack-server/pom.xml package -DskipTests

FROM eclipse-temurin:21-jre

RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/* \
    && groupadd --gid 1001 shopstack \
    && useradd --uid 1001 --gid shopstack --home-dir /app --shell /usr/sbin/nologin --no-create-home shopstack \
    && mkdir -p /app \
    && chown shopstack:shopstack /app

WORKDIR /app

COPY --from=build --chown=shopstack:shopstack /workspace/shopstack-server/target/*-exec.jar /app/app.jar

ENV JAVA_OPTS="-XX:MaxRAMPercentage=75.0 -XX:+UseG1GC -XX:+ExitOnOutOfMemoryError -Djava.security.egd=file:/dev/./urandom"

USER shopstack

EXPOSE 8081

HEALTHCHECK --interval=30s --timeout=5s --start-period=60s --retries=3 \
    CMD curl -fsS http://localhost:8081/actuator/health || exit 1

ENTRYPOINT ["sh", "-c", "exec java $JAVA_OPTS -jar /app/app.jar"]
