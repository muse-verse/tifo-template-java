# syntax=docker/dockerfile:1
# SPDX-License-Identifier: MIT-0
FROM eclipse-temurin:26.0.2.1_1-jdk-noble@sha256:9c0e8eddecccc0d5679b317b0c90fa7103ad25cae33df1c00280675eb681c7f8 AS build
WORKDIR /src
ARG VERSION=0.1.0-SNAPSHOT
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
COPY src/ src/
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -C -Drevision="$VERSION" -Dmaven.test.skip=true -Dspotless.skip=true -Dspotbugs.skip=true package

FROM eclipse-temurin:26.0.2.1_1-jre-noble@sha256:adfd44c114916dc79fa9a24087fbac34252096edb9892d1c2d9d82db3f8947b3
WORKDIR /app
COPY --from=build /src/target/service.jar service.jar
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/service.jar"]
