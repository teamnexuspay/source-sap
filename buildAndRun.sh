#!/usr/bin/env bash

set -Eeuo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
cd "$ROOT_DIR"

BUILD_ONLY=false
RUN_ONLY=false
SKIP_CONTRACTS=false
PROFILE=local
PORT="${PORT:-8084}"

usage() {
  cat <<'EOF'
Usage: ./buildAndRun.sh [options]

Options:
  --build-only            Build and test without starting the application
  --run-only              Start the application without rebuilding
  --skip-contracts        Skip XML contract sample validation
  --profile local|mock|demo  Select the Spring profile (default: local)
  -h, --help              Show this help
EOF
}

while (($# > 0)); do
  case "$1" in
    --build-only) BUILD_ONLY=true ;;
    --run-only) RUN_ONLY=true ;;
    --skip-contracts) SKIP_CONTRACTS=true ;;
    --profile)
      if (($# < 2)); then
        echo "--profile requires local, mock, or demo." >&2
        exit 2
      fi
      PROFILE="$2"
      shift
      ;;
    -h|--help)
      usage
      exit 0
      ;;
    *)
      echo "Unknown option: $1" >&2
      usage >&2
      exit 2
      ;;
  esac
  shift
done

if [[ "$BUILD_ONLY" == true && "$RUN_ONLY" == true ]]; then
  echo "--build-only and --run-only cannot be used together." >&2
  exit 2
fi

case "$PROFILE" in
  local|mock|demo) ;;
  *)
    echo "Unsupported profile '$PROFILE'; choose local, mock, or demo." >&2
    exit 2
    ;;
esac

if [[ ! "$PORT" =~ ^[0-9]+$ ]] || ((PORT < 1 || PORT > 65535)); then
  echo "PORT must be an integer from 1 to 65535." >&2
  exit 2
fi

require_command() {
  if ! command -v "$1" >/dev/null 2>&1; then
    echo "Missing required command: $1" >&2
    exit 1
  fi
}

require_command java
if [[ "$BUILD_ONLY" != true ]]; then
  require_command curl
  require_command lsof
fi
if [[ "$RUN_ONLY" != true && "$SKIP_CONTRACTS" != true ]]; then
  require_command python3
fi

if [[ "$BUILD_ONLY" != true ]] && lsof -nP -iTCP:"$PORT" -sTCP:LISTEN >/dev/null 2>&1; then
  echo "Port $PORT is already occupied. Stop its process before starting this service." >&2
  exit 1
fi

if [[ "$RUN_ONLY" != true ]]; then
  echo "==> Building and testing source-sap"
  ./gradlew --no-daemon --no-configuration-cache :service:build

  if [[ "$SKIP_CONTRACTS" != true ]]; then
    if ! python3 -c 'import lxml' >/dev/null 2>&1; then
      echo "==> Installing the XML contract validator dependency"
      python3 -m pip install --disable-pip-version-check lxml
    fi
    echo "==> Validating inbound XML contract samples"
    python3 contracts/tools/validate.py inbound contracts/samples/*_inbound.xml
    echo "==> Validating outbound XML contract samples"
    python3 contracts/tools/validate.py outbound contracts/samples/*_outbound.xml
  fi
fi

if [[ "$BUILD_ONLY" == true ]]; then
  echo "Build completed successfully."
  exit 0
fi

LOG_DIR="$(mktemp -d /tmp/source-sap-build-and-run.XXXXXX)"
APP_PID=""

cleanup() {
  if [[ -n "$APP_PID" ]] && kill -0 "$APP_PID" 2>/dev/null; then
    echo
    echo "Stopping source-sap..."
    kill -TERM "$APP_PID" 2>/dev/null || true
  fi
  if [[ -n "$APP_PID" ]]; then
    wait "$APP_PID" 2>/dev/null || true
  fi
  rm -rf "$LOG_DIR"
}
trap cleanup EXIT INT TERM

echo "==> Starting source-sap with profile '$PROFILE' on port $PORT"
PORT="$PORT" SPRING_PROFILES_ACTIVE="$PROFILE" \
  ./gradlew --no-daemon --no-configuration-cache :service:bootRun \
  >"$LOG_DIR/application.log" 2>&1 &
APP_PID=$!

READY_URL="http://127.0.0.1:$PORT/actuator/health/readiness"
for _ in $(seq 1 120); do
  if ! kill -0 "$APP_PID" 2>/dev/null; then
    echo "Application exited before becoming ready." >&2
    tail -n 100 "$LOG_DIR/application.log" >&2
    exit 1
  fi
  if curl --fail --silent --show-error --max-time 2 "$READY_URL" >/dev/null 2>&1; then
    echo "Application is ready."
    echo "  Profile:   $PROFILE"
    echo "  Swagger:   http://localhost:$PORT/swagger-ui/index.html"
    echo "  API docs:  http://localhost:$PORT/v3/api-docs"
    echo "  Readiness: $READY_URL"
    echo "Press Ctrl+C to stop."
    wait "$APP_PID"
    exit $?
  fi
  sleep 1
done

echo "Application did not become ready at $READY_URL within 120 seconds." >&2
tail -n 100 "$LOG_DIR/application.log" >&2
exit 1
