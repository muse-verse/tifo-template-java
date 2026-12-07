# syntax=docker/dockerfile:1
# SPDX-License-Identifier: MIT-0
FROM eclipse-temurin:25.0.5_8-jdk-noble@sha256:3c35c595580ae3342eb34e5832e8e516ded8e767efa4a5fe61b8644d44847b8e AS build
WORKDIR /src
ARG VERSION=0.1.0-SNAPSHOT
COPY .mvn/ .mvn/
COPY mvnw pom.xml ./
COPY src/ src/
RUN --mount=type=cache,target=/root/.m2 ./mvnw -B -C -Drevision="$VERSION" -Dmaven.test.skip=true -Dspotless.skip=true -Dspotbugs.skip=true package

FROM eclipse-temurin:25.0.5_8-jre-noble@sha256:23481dc33a759b79d62814ceb1ec27a0d1a84da9d7aab0609577427176fbb1b7
WORKDIR /app
COPY --from=build /src/target/service.jar service.jar
USER 10001:10001
EXPOSE 8080
ENTRYPOINT ["java", "-jar", "/app/service.jar"]
