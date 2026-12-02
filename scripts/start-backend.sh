#!/usr/bin/env bash
set -euo pipefail
PROJECT_DIR="$(cd "$(dirname "$0")/.." && pwd)"
if [[ -f "$PROJECT_DIR/.env" ]]; then
  set -a
  source "$PROJECT_DIR/.env"
  set +a
fi
source "$PROJECT_DIR/scripts/java-env.sh"
cd "$PROJECT_DIR/backend"
exec mvn spring-boot:run
