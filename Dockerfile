FROM eclipse-temurin:25-jdk AS build
WORKDIR /src
RUN apt-get update \
    && apt-get install -y --no-install-recommends maven \
    && rm -rf /var/lib/apt/lists/*
COPY pom.xml ./
COPY src ./src
RUN mvn -q -DskipTests package

FROM eclipse-temurin:25-jre
WORKDIR /app
RUN apt-get update \
    && apt-get install -y --no-install-recommends curl \
    && rm -rf /var/lib/apt/lists/*
COPY --from=build /src/target/chatnext-*.jar /app/app.jar
ENV CHATNEXT_TOKEN=dev-token
ENV CHATNEXT_DB_PATH=/data/chatnext.db
ENV CHATNEXT_SETTINGS_PATH=/data/llm-settings.json
ENV CHATNEXT_WORK_DIR=/workspace
EXPOSE 8080
HEALTHCHECK --interval=30s --timeout=5s --start-period=40s --retries=3 \
    CMD curl -fsS -H "X-ChatNext-Token: ${CHATNEXT_TOKEN}" http://localhost:8080/api/chat/health || exit 1
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "/app/app.jar"]
