FROM eclipse-temurin:25-jdk-noble AS builder
WORKDIR /workspace
COPY gradlew build.gradle settings.gradle ./
COPY gradle ./gradle
COPY src ./src
RUN chmod +x gradlew \
    && ./gradlew --no-daemon bootJar \
    && cp build/libs/*.jar /app.jar

FROM eclipse-temurin:25-jre-noble
WORKDIR /app
RUN groupadd --system --gid 10001 app \
    && useradd --no-log-init --system --uid 10001 --gid app --home-dir /app app
COPY --from=builder --chown=app:app /app.jar /app/app.jar
USER app:app
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
