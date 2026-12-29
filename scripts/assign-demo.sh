#!/usr/bin/env sh
set -eu
cd "$(dirname "$0")/.."
docker compose run --rm --no-deps --entrypoint java backend -jar app.jar --assign-demo --server.port=0
