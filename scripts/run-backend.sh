#!/usr/bin/env sh
set -eu
cd "$(dirname "$0")/.."
set -a
. ./.env
set +a
export MAVEN_USER_HOME="$PWD/.tooling/maven"
exec ./backend/mvnw -f backend/pom.xml -Dmaven.repo.local="$PWD/.tooling/repository" spring-boot:run
