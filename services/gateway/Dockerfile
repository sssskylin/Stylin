FROM gradle:9.1.0-jdk25 AS build
WORKDIR /src
COPY . .

RUN --mount=type=cache,target=/home/gradle/.gradle \
    chmod +x ./gradlew && ./gradlew :services:gateway:installDist --no-daemon --console=plain

FROM eclipse-temurin:25-jre-alpine
RUN addgroup -S app && adduser -S app -G app
WORKDIR /opt/app
COPY --from=build --chown=app:app /src/services/gateway/build/install/gateway/ ./
USER app
EXPOSE 8080
HEALTHCHECK --interval=10s --timeout=3s --start-period=40s --retries=5 CMD wget -qO- http://localhost:8080/health
ENTRYPOINT ["bin/gateway"]
