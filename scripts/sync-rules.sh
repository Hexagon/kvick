#!/usr/bin/env bash
# Copies the packs and the trigger registry from Hexagon/kvick-rules into rules/, and records the commit in
# rules/UPSTREAM. The app bundles rules/packs/; core's ExamplesTest runs their examples.
#
#   scripts/sync-rules.sh                 # from GitHub, main
#   scripts/sync-rules.sh ../kvick-rules  # from a local checkout (its HEAD)
#
# kvick-rules is the source: never edit rules/ here by hand.
set -euo pipefail
cd "$(dirname "$0")/.."

src="${1:-}"
tmp=""
if [ -z "$src" ]; then
  tmp=$(mktemp -d)
  git clone --quiet --depth 1 https://github.com/Hexagon/kvick-rules "$tmp"
  src="$tmp"
fi
commit=$(git -C "$src" rev-parse HEAD)

rm -rf rules/packs
mkdir -p rules/packs
cp "$src"/packs/*.toml rules/packs/
cp "$src"/triggers.toml rules/triggers.toml
printf 'https://github.com/Hexagon/kvick-rules/commit/%s\n' "$commit" > rules/UPSTREAM
[ -n "$tmp" ] && rm -rf "$tmp"
echo "Synced $(ls rules/packs | wc -l) packs from kvick-rules ${commit:0:12}"
