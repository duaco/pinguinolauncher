#!/usr/bin/env bash
# version.sh <apk> <número>: la ficha que la app consulta para saber si hay algo nuevo. NOTES = mensaje del commit.
set -eu
jq -n --argjson code "$2" --arg sha "$(sha256sum "$1" | cut -d' ' -f1)" --argjson size "$(stat -c %s "$1")" \
  --arg notes "$(printf %s "${NOTES:-}" | head -1 | sed 's/ *\[emu\] *//')" \
  '{code: $code, name: "1.0.\($code)", sha256: $sha, size: $size, notes: $notes}'
