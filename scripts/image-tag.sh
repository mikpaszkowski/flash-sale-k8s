#!/usr/bin/env bash
# Wypisuje tag obrazu usługi: SHA ostatniego commita, który zmienił coś, z czego ten obraz powstaje.
# Użycie: scripts/image-tag.sh <usługa>
set -euo pipefail

service="${1:-}"
cd "$(git rev-parse --show-toplevel)"

if [ -z "$service" ] || [ ! -f "services/$service/Dockerfile" ]; then
  echo "Użycie: scripts/image-tag.sh <usługa>, np. payment-provider-mock" >&2
  exit 2
fi

git log -1 --format=%H -- \
  "services/$service" libs pom.xml .mvn mvnw .dockerignore
