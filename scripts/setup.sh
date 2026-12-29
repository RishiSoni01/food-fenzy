#!/usr/bin/env sh
set -eu
cd "$(dirname "$0")/.."
if [ ! -f .env ]; then
  umask 077
  printf 'DATABASE_PASSWORD=%s\n' "$(openssl rand -hex 24)" > .env
  echo 'Created .env with a random local database password.'
else
  echo 'Keeping your existing .env.'
fi
