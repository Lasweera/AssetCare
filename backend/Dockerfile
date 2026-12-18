FROM eclipse-temurin:25-jdk-alpine AS build
WORKDIR /src
COPY mvnw pom.xml ./
COPY .mvn .mvn
COPY src src
# The cache survives a failed build, so a dropped download is not fetched from the start again.
RUN --mount=type=cache,target=/root/.m2 \
  sh mvnw -q -B -Dmaven.test.skip=true -Dmaven.wagon.http.retryHandler.count=5 package

FROM eclipse-temurin:25-jre
# Reads text in photos and scans. Run by the API as a separate program.
RUN apt-get update && apt-get install -y --no-install-recommends tesseract-ocr tesseract-ocr-eng tesseract-ocr-sin tesseract-ocr-tam wget \
  && rm -rf /var/lib/apt/lists/*
RUN groupadd -r app && useradd -r -g app app && mkdir -p /data/uploads && chown -R app:app /data
USER app
WORKDIR /app
COPY --from=build /src/target/*.jar app.jar
ENV SPRING_PROFILES_ACTIVE=prod STORAGE_DIR=/data/uploads MANAGEMENT_ADDRESS=0.0.0.0 OCR_COMMAND=tesseract
EXPOSE 3000
HEALTHCHECK --interval=15s --timeout=3s --start-period=60s --retries=5 \
  CMD wget -qO /dev/null http://127.0.0.1:9090/actuator/health/readiness || exit 1
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=75", "-XX:+ExitOnOutOfMemoryError", "-jar", "app.jar"]
