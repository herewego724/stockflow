FROM eclipse-temurin:21-jre-alpine
WORKDIR /app
COPY --chown=10001:10001 build/libs/stockflow-0.0.1-SNAPSHOT.jar /app/stockflow.jar
USER 10001:10001
ENV JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=65.0 -XX:+ExitOnOutOfMemoryError"
EXPOSE 8080
HEALTHCHECK --interval=15s --timeout=5s --start-period=60s --retries=3 \
  CMD wget -q -O /dev/null http://127.0.0.1:8080/api/ready || exit 1
ENTRYPOINT ["java", "-jar", "/app/stockflow.jar"]
