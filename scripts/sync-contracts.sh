#!/usr/bin/env bash
# Copies the API contracts from a doc-vault-backend checkout into contracts/ and records its commit.
# Usage: scripts/sync-contracts.sh <path-to-doc-vault-backend>
set -euo pipefail
backend="${1:?usage: $0 <path-to-doc-vault-backend>}"
src="$backend/packages/contracts"
dest="$(cd "$(dirname "$0")/.." && pwd)/contracts"
test -f "$src/openapi.json" || { echo "no contracts at $src" >&2; exit 1; }
rm -rf "$dest/fixtures/api" "$dest/fixtures/layout" "$dest/schemas"
mkdir -p "$dest/fixtures" "$dest/schemas"
cp "$src/openapi.json" "$dest/openapi.json"
cp -R "$src/fixtures/api" "$dest/fixtures/api"
cp -R "$src/fixtures/layout" "$dest/fixtures/layout"
cp "$src/schemas/events.schema.json" "$dest/schemas/events.schema.json"
cp "$src/schemas/ask-stream.schema.json" "$dest/schemas/ask-stream.schema.json"
cp "$src/fixtures/examples.json" "$dest/fixtures/examples.json"
echo "doc-vault-backend@$(git -C "$backend" rev-parse --short HEAD)" > "$dest/SOURCE"
echo "contracts synced from $(cat "$dest/SOURCE"); run ./gradlew :shared:testAndroidHostTest"
