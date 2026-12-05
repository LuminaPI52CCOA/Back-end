FROM eclipse-temurin:21-jre-alpine
WORKDIR /app

RUN addgroup -S spring && adduser -S spring -G spring \
    && mkdir -p /var/log/backend \
    && chown -R spring:spring /var/log/backend

# JAR gerado pelo GitHub Actions
COPY --chown=spring:spring target/*.jar app.jar

USER spring:spring

EXPOSE 8080
ENTRYPOINT ["java", "-jar", "app.jar"]
