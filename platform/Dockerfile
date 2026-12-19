# syntax=docker/dockerfile:1.7
# Platform imajı (G3). Build context depo köküdür (parent POM gerekir).
# Kullanım: docker build -f platform/Dockerfile -t depmap/platform:dev .
# İmaj ortamdan bağımsızdır: config/ ve taranacak servis kökleri imaja girmez, çalışma anında volume ve
# ortam değişkeniyle verilir (SERVICES_YAML_PATH, DEPENDENCIES_YAML_PATH, STATIC_SCAN_ROOTS).

FROM maven:3.9.11-eclipse-temurin-17 AS build
WORKDIR /src
# Maven reaktörü -pl ile bile tüm modül POM'larını okur; testbed'in yalnızca POM'ları yeterli.
COPY pom.xml ./
COPY testbed/pom.xml testbed/
COPY testbed/service-common/pom.xml testbed/service-common/
COPY testbed/example-service/pom.xml testbed/example-service/
COPY testbed/customer/pom.xml testbed/customer/
COPY testbed/account/pom.xml testbed/account/
COPY testbed/channel-api/pom.xml testbed/channel-api/
COPY testbed/transfer/pom.xml testbed/transfer/
COPY testbed/fraud/pom.xml testbed/fraud/
COPY testbed/ledger/pom.xml testbed/ledger/
COPY testbed/notification/pom.xml testbed/notification/
COPY platform/ platform/
# Testler imajda değil, mvn verify'da koşar (Testcontainers Docker ister, imaj inşasında yoktur);
# test kaynakları context'e gönderilmediği için derlenmeleri de atlanır.
RUN --mount=type=cache,target=/root/.m2 \
    mvn -q -B -pl platform -Dmaven.test.skip=true package \
    && cp platform/target/platform-*.jar /src/app.jar

FROM eclipse-temurin:17.0.17_10-jre
RUN groupadd --system app && useradd --system --gid app --no-create-home app
COPY --from=build /src/app.jar /app/app.jar
USER app
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/app.jar"]
