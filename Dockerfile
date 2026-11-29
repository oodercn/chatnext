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
COPY --from=build /src/target/chatnext-*.jar /app/app.jar
ENV CHATNEXT_TOKEN=dev-token
ENV CHATNEXT_DB_PATH=/data/chatnext.db
ENV CHATNEXT_SETTINGS_PATH=/data/llm-settings.json
ENV CHATNEXT_WORK_DIR=/workspace
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
