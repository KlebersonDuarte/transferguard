FROM maven:3.10.3-eclipse-temurin-25 AS build
ARG SERVICE
WORKDIR /build
COPY . .
RUN --mount=type=cache,target=/root/.m2,sharing=locked \
    mvn -B -ntp -q -pl ${SERVICE} -am -DskipTests -Dspotless.check.skip package

FROM eclipse-temurin:25-jre-alpine
ARG SERVICE
WORKDIR /app
RUN apk upgrade --no-cache && apk add --no-cache gcompat && adduser -S -H app
COPY --from=build /build/${SERVICE}/target/${SERVICE}.jar app.jar
USER app
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=60", "-jar", "app.jar"]
