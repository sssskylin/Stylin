FROM gradle:9.1.0-jdk25 AS build
WORKDIR /src
COPY . .

RUN --mount=type=cache,target=/home/gradle/.gradle \
    chmod +x ./gradlew && ./gradlew :services:subscription:app:installDist --no-daemon --console=plain

FROM eclipse-temurin:25-jre-alpine
RUN addgroup -S app && adduser -S app -G app
WORKDIR /opt/app
COPY --from=build --chown=app:app /src/services/subscription/app/build/install/app/ ./
USER app
EXPOSE 9092
HEALTHCHECK --interval=10s --timeout=3s --start-period=40s --retries=5 CMD nc -z localhost 9092

ENTRYPOINT ["bin/app"]
