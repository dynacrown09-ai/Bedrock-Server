#!/bin/sh
# Starts the ChatGPT server for Pocket Phone. Settings come from backend/.env (see .env.example).
# Usage: backend/run.sh
set -e
cd "$(dirname "$0")"
if [ -f .env ]; then
  # Only HOST and PORT are needed here; the server reads the rest itself.
  HOST="${HOST:-$(sed -n 's/^HOST=//p' .env | tail -1)}"
  PORT="${PORT:-$(sed -n 's/^PORT=//p' .env | tail -1)}"
fi
PYTHON="${PYTHON:-python3}"
exec "$PYTHON" -m uvicorn app.server:app --host "${HOST:-127.0.0.1}" --port "${PORT:-8000}"
