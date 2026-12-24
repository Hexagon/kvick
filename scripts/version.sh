#!/usr/bin/env bash
# The version name and versionCode, as name= and code= lines for $GITHUB_OUTPUT.
#
#   scripts/version.sh v0.1.4  # of a tag (release.yml)
#   scripts/version.sh         # of the newest version in CHANGELOG.md (CI)
#
# versionCode grows with every release, as Google Play requires: the pre-release number (1-98) is the last two digits,
# and the final release is 99. 0.1.0-beta.15 → 10015, 0.1.0 → 10099, 0.1.1 → 10199.
set -euo pipefail
cd "$(dirname "$0")/.."

tag="${1-$(sed -n 's/^## \([0-9]\)/\1/p' CHANGELOG.md | sed -n 1p)}"
v="${tag#v}"; v="${v#.}" # v1.2.3 and v.1.2.3 both give 1.2.3
if ! [[ "$v" =~ ^([0-9]+)\.([0-9]{1,2})\.([0-9]{1,2})(-[a-z]+\.([0-9]{1,2}))?$ ]]; then
  echo "Not a version (1.2.3 or 1.2.3-beta.4): $tag" >&2; exit 1
fi
major=$((10#${BASH_REMATCH[1]})) minor=$((10#${BASH_REMATCH[2]})) patch=$((10#${BASH_REMATCH[3]})) pre=99
if [ -n "${BASH_REMATCH[4]}" ]; then
  pre=$((10#${BASH_REMATCH[5]}))
  if [ "$pre" -lt 1 ] || [ "$pre" -gt 98 ]; then echo "Pre-release number must be 1-98: $tag" >&2; exit 1; fi
fi
echo "name=$v"
echo "code=$((major * 1000000 + minor * 10000 + patch * 100 + pre))"
