#!/usr/bin/env sh
set -eu
cd "$(dirname "$0")/.."
docker compose run --rm --no-deps --entrypoint java backend -jar app.jar --bootstrap-admin --server.port=0
