# syntax=docker/dockerfile:1
FROM apacheignite/ignite:2.18.0 AS ignite
FROM eclipse-temurin:27-jdk-resolute AS build
WORKDIR /src
COPY --from=ignite /opt/ignite/apache-ignite/libs/ignite-core-2.18.0.jar /src/ignite-core.jar
COPY BootstrapIgnite.java /src/
RUN javac --release 27 -cp /src/ignite-core.jar -d /app /src/BootstrapIgnite.java

# This is a network client, not an Ignite server. Keep its JVM on the CRM baseline.
FROM eclipse-temurin:27-jre-resolute AS runtime
USER 0
COPY --from=ignite /opt/ignite/apache-ignite/libs/*.jar /opt/ignite/apache-ignite/libs/
COPY --from=build /app /app
ENTRYPOINT ["java", "--add-opens=java.base/java.nio=ALL-UNNAMED", "--add-opens=java.base/java.util=ALL-UNNAMED", "-cp", "/app:/opt/ignite/apache-ignite/libs/*", "BootstrapIgnite"]
