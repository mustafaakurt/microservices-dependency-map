# syntax=docker/dockerfile:1.7
# Yedi test servisinin ortak imajı. Build context depo köküdür (parent POM gerekir).
# Kullanım: docker build -f testbed/Dockerfile --build-arg SERVICE=example-service -t depmap/example-service:dev .
# SERVICE hem Maven modül klasörü hem servis adıdır; tek kaynak olduğu için spring.application.name
# ile OTel service.name ayrışamaz.

ARG SERVICE

FROM maven:3.9.11-eclipse-temurin-17 AS build
ARG SERVICE
WORKDIR /src
# Maven reaktörü -pl ile bile tüm modül POM'larını okur; platform'un yalnızca POM'u yeterli.
COPY pom.xml ./
COPY platform/pom.xml platform/
COPY testbed/ testbed/
# Testler imajda değil, mvn verify'da koşar; imaj inşası hızlı ve ağdan bağımsız kalsın.
RUN --mount=type=cache,target=/root/.m2 \
    mvn -q -B -pl "testbed/${SERVICE}" -am -DskipTests package

FROM eclipse-temurin:17.0.17_10-jre
ARG SERVICE
ARG OTEL_AGENT_VERSION=2.33.1

# Sürüm ve checksum sabit: imaj her inşada aynı agent'ı içerir.
ADD --checksum=sha256:e43a270df53c6f423e0ab157be9c27ccc01d5dc3232e162fe54777573db2f149 \
    https://repo1.maven.org/maven2/io/opentelemetry/javaagent/opentelemetry-javaagent/${OTEL_AGENT_VERSION}/opentelemetry-javaagent-${OTEL_AGENT_VERSION}.jar \
    /otel/opentelemetry-javaagent.jar

RUN groupadd --system app && useradd --system --gid app --no-create-home app \
    && chmod 0444 /otel/opentelemetry-javaagent.jar
COPY --from=build /src/testbed/${SERVICE}/target/app.jar /app/app.jar

# always_on (%100 örnekleme): test ortamında her isteğin trace'i olmalı, yoksa bağımlılık kaçabilir.
# Metrics ve logs kapalı: B1 Collector'ında yalnızca traces pipeline var; açık kalırsa agent sürekli hata loglar.
ENV SPRING_APPLICATION_NAME=${SERVICE} \
    OTEL_SERVICE_NAME=${SERVICE} \
    OTEL_TRACES_SAMPLER=always_on \
    OTEL_EXPORTER_OTLP_PROTOCOL=http/protobuf \
    OTEL_EXPORTER_OTLP_ENDPOINT=http://otel-collector:4318 \
    OTEL_METRICS_EXPORTER=none \
    OTEL_LOGS_EXPORTER=none

USER app
EXPOSE 8080
ENTRYPOINT ["java", "-javaagent:/otel/opentelemetry-javaagent.jar", "-jar", "/app/app.jar"]
