FROM maven:3.9-eclipse-temurin-21 AS build
WORKDIR /src
COPY server/pom.xml .
COPY server/core/pom.xml core/
COPY server/app/pom.xml app/
RUN mvn -q -B dependency:go-offline -DexcludeArtifactIds=astra-core || true
COPY server/ .
RUN mvn -q -B -DskipTests package

FROM eclipse-temurin:21-jre
RUN useradd --system --no-create-home astra
USER astra
COPY --from=build /src/app/target/astra-server.jar /astra-server.jar
ENV ASTRA_ADDRESS=0.0.0.0
EXPOSE 8090
ENTRYPOINT ["java", "-XX:MaxRAMPercentage=70", "-jar", "/astra-server.jar"]
