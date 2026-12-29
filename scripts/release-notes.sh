#!/bin/sh
# Prints the release notes of a version from CHANGELOG.md: every entry since the previous release, because main
# usually receives several versions at once. Used by the release jobs on GitHub and GitLab.
#
#   scripts/release-notes.sh <version> [previous version]
#
# The previous version defaults to the highest tag below <version>; without any, only the entry of <version> is used.
set -eu

VERSION=${1:?usage: release-notes.sh <version> [previous version]}
VERSION=${VERSION#v}
cd "$(dirname "$0")/.."

# Shared by both awk calls: 3.12.2 -> 3012002
NUM='function num(v, p) { split(v, p, "."); return p[1] * 1000000 + p[2] * 1000 + p[3] }'

PREVIOUS=${2:-$(git ls-remote --tags origin 2>/dev/null | awk -v version="$VERSION" "$NUM"'
  match($2, /^refs\/tags\/v[0-9]+\.[0-9]+\.[0-9]+$/) {
    v = substr($2, 12)
    if (num(v) < num(version) && num(v) > num(best)) best = v
  }
  END { print best }')}
PREVIOUS=${PREVIOUS#v}
if [ -n "$PREVIOUS" ]; then
  echo "Release notes of $VERSION: everything since $PREVIOUS" >&2
else
  echo "Release notes of $VERSION: no previous release found, only its own entry" >&2
fi

NOTES=$(awk -v version="$VERSION" -v previous="$PREVIOUS" "$NUM"'
  # Link targets at the end of the file
  /^\[[^]]+\]: / { next }
  /^## / {
    # A heading names one version or a range: "3.8.1 to 3.8.8"
    low = high = 0
    rest = $0
    while (match(rest, /[0-9]+\.[0-9]+\.[0-9]+/)) {
      n = num(substr(rest, RSTART, RLENGTH))
      if (!low || n < low) low = n
      if (n > high) high = n
      rest = substr(rest, RSTART + RLENGTH)
    }
    if (previous == "") keep = low && low <= num(version) && high >= num(version)
    else keep = high > num(previous) && low <= num(version)
    gsub(/[][]/, "")
  }
  keep { print }
' CHANGELOG.md)

if [ -n "$NOTES" ]; then
  printf '%s\n\n' "$NOTES"
else
  echo "No entry for $VERSION in CHANGELOG.md" >&2
fi
URL=https://github.com/gregPerlinLi/CertVault
echo "[Changelog]($URL/blob/main/CHANGELOG.md) · [更新日志]($URL/blob/main/CHANGELOG_CN.md) · [Wiki]($URL/wiki)"
