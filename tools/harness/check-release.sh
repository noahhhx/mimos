#!/usr/bin/env bash
# What CI checks against the last release, runnable locally: the contract
# only adds, every operation documents itself, shipped migrations are
# untouched, and the export format moved with its shape.
set -euo pipefail
cd "$(git rev-parse --show-toplevel)"
node tools/harness/src/contract-additive.ts --lint contracts/api/openapi.yaml
tag=$(git describe --tags --abbrev=0 --match 'v*' 2>/dev/null || true)
if [ -z "$tag" ]; then
  echo "No v* tag here (a shallow clone?); skipping the checks against the last release."
  exit 0
fi
released=$(mktemp)
trap 'rm -f "$released"' EXIT
git show "$tag:contracts/api/openapi.yaml" > "$released"
node tools/harness/src/contract-additive.ts "$released" contracts/api/openapi.yaml
node tools/harness/src/migrations-frozen.ts "$tag"
node tools/harness/src/export-format.ts --since "$tag"
