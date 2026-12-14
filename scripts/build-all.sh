#!/usr/bin/env bash
set -euo pipefail

API_ROOT="$(cd "$(dirname "$0")/.." && pwd)"
WEB_ROOT="${WEB_ROOT:-$(cd "${API_ROOT}/../web" 2>/dev/null && pwd)}"

if [[ -z "${JAVA_HOME:-}" ]] && /usr/libexec/java_home -v 17 &>/dev/null; then
  export JAVA_HOME="$(/usr/libexec/java_home -v 17)"
fi

echo "=== api (Spring) ==="
(
  cd "$API_ROOT"
  if [[ -x ./mvnw ]]; then
    ./mvnw -q clean package -DskipTests
  elif command -v mvn >/dev/null 2>&1; then
    mvn -q clean package -DskipTests
  else
    echo "Install JDK 17+ and Maven (brew install maven)" >&2
    exit 1
  fi
)

if [[ ! -d "${WEB_ROOT}" ]]; then
  echo "=== web (Next) === skipped — clone web repo as sibling: ../web (or set WEB_ROOT)" >&2
  exit 0
fi

echo "=== web (Next) ==="
(
  cd "$WEB_ROOT"
  export NEXT_PUBLIC_SITE_URL="${NEXT_PUBLIC_SITE_URL:-http://localhost:3000}"
  npm run build
)

echo "All builds succeeded."