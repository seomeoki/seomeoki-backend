FROM eclipse-temurin:21-jre
RUN useradd --system --uid 10001 app
COPY app.jar /app/app.jar
USER 10001
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
