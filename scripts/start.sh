#!/usr/bin/env sh
set -eu
cd "$(dirname "$0")/.."
./scripts/setup.sh
docker compose up --build -d --wait --wait-timeout 180
printf '\nFood Fenzy: http://localhost:8088\nMailpit: http://localhost:8025\n'
