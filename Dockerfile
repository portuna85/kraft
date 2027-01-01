FROM eclipse-temurin:25-jdk AS build
WORKDIR /src
COPY gradlew settings.gradle build.gradle ./
COPY gradle gradle
COPY src src
RUN sh ./gradlew bootJar --no-daemon --console=plain

FROM eclipse-temurin:25-jre
RUN useradd --system --uid 10001 kraft && mkdir -p /app/logs && chown kraft /app/logs
WORKDIR /app
COPY --from=build /src/build/libs/*.jar app.jar
USER kraft
ENV KRAFT_LOG_DIR=/app/logs
EXPOSE 8080
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-jar", "app.jar"]
