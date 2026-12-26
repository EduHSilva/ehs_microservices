#!/bin/bash

set -e

cd "$(dirname "$0")"

export APP_VERSION="${APP_VERSION:-$(git describe --tags --always --dirty 2>/dev/null || echo dev)}"
export GIT_COMMIT="${GIT_COMMIT:-$(git rev-parse HEAD 2>/dev/null || echo unknown)}"

echo "Building images and starting containers..."
echo "APP_VERSION=${APP_VERSION} GIT_COMMIT=${GIT_COMMIT}"
#mvn dependency:purge-local-repository
docker compose up --build
