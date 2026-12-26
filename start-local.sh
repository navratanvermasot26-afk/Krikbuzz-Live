#!/usr/bin/env bash
set -euo pipefail

ROOT_DIR="$(cd "$(dirname "${BASH_SOURCE[0]}")" && pwd)"
AI_PID=""
JAVA_PID=""

cleanup() {
  echo "Stopping Krikbuzz Live services..."
  [[ -n "${JAVA_PID}" ]] && kill "${JAVA_PID}" 2>/dev/null || true
  [[ -n "${AI_PID}" ]] && kill "${AI_PID}" 2>/dev/null || true
}
trap cleanup EXIT INT TERM

if [[ -f "${ROOT_DIR}/.env" ]]; then
  set -a
  source "${ROOT_DIR}/.env"
  set +a
fi

JAVA_BIN=""
if [[ -x "/tmp/krikz-toolchain/jdk-21.0.13.1+2/Contents/Home/bin/java" ]]; then
  JAVA_BIN="/tmp/krikz-toolchain/jdk-21.0.13.1+2/Contents/Home/bin/java"
  export JAVA_HOME="/tmp/krikz-toolchain/jdk-21.0.13.1+2/Contents/Home"
elif command -v java >/dev/null 2>&1; then
  JAVA_BIN="$(command -v java)"
fi

MVN_BIN=""
if command -v mvn >/dev/null 2>&1; then
  MVN_BIN="$(command -v mvn)"
elif [[ -x "/tmp/krikz-toolchain/apache-maven-3.9.9/bin/mvn" ]]; then
  MVN_BIN="/tmp/krikz-toolchain/apache-maven-3.9.9/bin/mvn"
fi

if lsof -i ":${AI_SERVICE_PORT:-8001}" >/dev/null 2>&1; then
  echo "Python AI microservice is already running on port ${AI_SERVICE_PORT:-8001}."
else
  echo "Starting Python AI microservice on port ${AI_SERVICE_PORT:-8001}..."
  (
    cd "${ROOT_DIR}/ai-service"
    .venv/bin/uvicorn app.main:app --host 0.0.0.0 --port "${AI_SERVICE_PORT:-8001}"
  ) &
  AI_PID=$!
fi

if lsof -i ":${SERVER_PORT:-8080}" >/dev/null 2>&1; then
  echo "Java Spring Boot backend is already running on port ${SERVER_PORT:-8080}."
else
  echo "Starting Java Spring Boot backend on port ${SERVER_PORT:-8080}..."
  (
    cd "${ROOT_DIR}/backend-java"
    if [[ -f target/krikbuzz-live-1.0.0.jar && -n "${JAVA_BIN}" ]]; then
      "${JAVA_BIN}" -jar target/krikbuzz-live-1.0.0.jar
    elif [[ -n "${MVN_BIN}" ]]; then
      "${MVN_BIN}" spring-boot:run
    else
      echo "Error: Java 21 / Maven not found and target/krikbuzz-live-1.0.0.jar could not be launched." >&2
      exit 1
    fi
  ) &
  JAVA_PID=$!
fi

echo "Krikbuzz Live URLs:"
echo "  App:        http://localhost:${SERVER_PORT:-8080}"
echo "  Java API:   http://localhost:${SERVER_PORT:-8080}/api/health"
echo "  AI Service: http://localhost:${AI_SERVICE_PORT:-8001}/health"

if [[ -n "${AI_PID}" || -n "${JAVA_PID}" ]]; then
  wait
fi
