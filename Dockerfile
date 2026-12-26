FROM maven:3.9.11-eclipse-temurin-25 AS builder

WORKDIR /app

COPY . .

ARG SERVICE_NAME

RUN --mount=type=cache,target=/root/.m2 \
    mvn -B clean package \
    -pl ${SERVICE_NAME} \
    -am \
    -DskipTests

FROM eclipse-temurin:25-jre

ARG APP_VERSION=dev
ARG GIT_COMMIT=unknown
LABEL org.opencontainers.image.version="${APP_VERSION}" \
      org.opencontainers.image.revision="${GIT_COMMIT}"
ENV APP_VERSION="${APP_VERSION}" \
    GIT_COMMIT="${GIT_COMMIT}"

WORKDIR /app

RUN apt-get update \
    && apt-get install -y --no-install-recommends wget \
    && rm -rf /var/lib/apt/lists/*

ARG SERVICE_NAME

COPY --from=builder /app/${SERVICE_NAME}/target/${SERVICE_NAME}-*.jar app.jar

EXPOSE 8080

ENTRYPOINT ["java", "-jar", "/app/app.jar"]