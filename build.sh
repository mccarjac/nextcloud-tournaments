#!/usr/bin/env bash
# Builds the frontend in a Node 22 container (the host's Node is too old).
set -euo pipefail
cd "$(dirname "$0")"
docker run --rm -u "$(id -u):$(id -g)" -e npm_config_cache=/tmp/npm -v "$PWD:/app" -w /app node:22 \
  sh -c '[ -d node_modules ] || npm install --no-audit --no-fund; npm run build'
