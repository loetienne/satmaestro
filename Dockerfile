# Build: ./scripts/fetch-orekit-data.sh && mvn -DskipTests package && docker build -t satmaestro .
# Run:   docker run -p 8080:8080 -v satmaestro-data:/app/data satmaestro
FROM eclipse-temurin:21-jre

WORKDIR /app
RUN useradd --system --uid 1001 satmaestro \
    && mkdir -p /app/data \
    && chown satmaestro /app/data
COPY target/satmaestro-*.jar app.jar
COPY orekit-data/ orekit-data/
USER satmaestro
# Last SatNOGS DB download, kept across restarts (satmaestro.satnogs-db.storage-dir).
VOLUME /app/data

EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
