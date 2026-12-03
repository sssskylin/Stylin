FROM gradle:9.1.0-jdk25 AS build
WORKDIR /src
COPY . .

RUN --mount=type=cache,target=/home/gradle/.gradle \
    chmod +x ./gradlew && ./gradlew :services:collage:app:installDist --no-daemon --console=plain

FROM eclipse-temurin:25-jre
RUN useradd --system --no-create-home app
WORKDIR /opt/app
COPY --from=build --chown=app:app /src/services/collage/app/build/install/app/ ./
USER app
EXPOSE 9094
HEALTHCHECK --interval=10s --timeout=3s --start-period=40s --retries=5 CMD bash -c "echo > /dev/tcp/localhost/9094"

ENTRYPOINT ["bin/app"]
