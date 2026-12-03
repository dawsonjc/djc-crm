# syntax=docker/dockerfile:1
FROM apacheignite/ignite:2.18.0 AS ignite
FROM eclipse-temurin:21-jdk AS build
WORKDIR /src
COPY --from=ignite /opt/ignite/apache-ignite/libs/ignite-core-2.18.0.jar /src/ignite-core.jar
COPY BootstrapIgnite.java /src/
RUN javac --release 21 -cp /src/ignite-core.jar -d /app /src/BootstrapIgnite.java

FROM ignite
USER 0
COPY --from=build /app /app
ENTRYPOINT ["java", "--add-opens=java.base/java.nio=ALL-UNNAMED", "--add-opens=java.base/java.util=ALL-UNNAMED", "-cp", "/app:/opt/ignite/apache-ignite/libs/*", "BootstrapIgnite"]
