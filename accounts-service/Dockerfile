FROM maven:3.10.3-eclipse-temurin-25 AS build
WORKDIR /build
COPY pom.xml .
COPY accounts-service/pom.xml accounts-service/
COPY accounts-service/src/main accounts-service/src/main
RUN --mount=type=cache,target=/root/.m2 \
    mvn -B -ntp -q -pl accounts-service -DskipTests package

FROM eclipse-temurin:25-jre-alpine
WORKDIR /app
RUN adduser -S -H app
COPY --from=build /build/accounts-service/target/accounts-service.jar app.jar
USER app
EXPOSE 8081
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=60", "-jar", "app.jar"]
