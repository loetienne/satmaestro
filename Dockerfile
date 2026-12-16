# Build: ./scripts/fetch-orekit-data.sh && mvn -DskipTests package && docker build -t satmaestro .
# Run:   docker run -p 8080:8080 satmaestro
FROM eclipse-temurin:21-jre

WORKDIR /app
RUN useradd --system --uid 1001 satmaestro
COPY target/satmaestro-*.jar app.jar
COPY orekit-data/ orekit-data/
USER satmaestro

EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
