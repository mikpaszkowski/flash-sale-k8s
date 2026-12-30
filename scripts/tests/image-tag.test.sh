#!/usr/bin/env bash
# Testy scripts/image-tag.sh na tymczasowym repozytorium git.
set -euo pipefail

SCRIPT="$(cd "$(dirname "$0")/.." && pwd)/image-tag.sh"
REPO="$(mktemp -d)"
trap 'rm -rf "$REPO"' EXIT
failures=0

ok() { echo "  ok    $1"; }
fail() { echo "  FAIL  $1"; failures=$((failures + 1)); }
expect_same() { if [ "$2" = "$3" ]; then ok "$1"; else fail "$1: '$2' != '$3'"; fi; }
expect_changed() { if [ -n "$3" ] && [ "$2" != "$3" ]; then ok "$1"; else fail "$1: '$2' -> '$3'"; fi; }
expect_code() {
  local name=$1 want=$2 got=0
  shift 2
  "$@" >/dev/null 2>&1 || got=$?
  expect_same "$name" "$got" "$want"
}

cd "$REPO"
git init -q .
git config user.email test@example.com
git config user.name test
commit() { git add -A && git commit -q -m "$1"; }

mkdir -p services/a services/b docs
touch services/a/Dockerfile services/b/Dockerfile pom.xml docs/x
commit "start"
a0=$("$SCRIPT" a) || a0=""
b0=$("$SCRIPT" b) || b0=""
expect_same "tag to pełny SHA commita" "$a0" "$(git rev-parse HEAD)"

echo 1 > services/a/Main.java && commit "zmiana w a"
a1=$("$SCRIPT" a) || a1=""
expect_changed "zmiana w usłudze zmienia jej tag" "$a0" "$a1"
expect_same "zmiana w usłudze a nie zmienia tagu b" "$("$SCRIPT" b || true)" "$b0"

echo 1 > docs/x && commit "zmiana w docs"
expect_same "zmiana w docs nie zmienia tagu" "$("$SCRIPT" a || true)" "$a1"

echo 1 > pom.xml && commit "zmiana w pom.xml"
expect_changed "zmiana w pom.xml zmienia tag a" "$a1" "$("$SCRIPT" a || true)"
expect_changed "zmiana w pom.xml zmienia tag b" "$b0" "$("$SCRIPT" b || true)"

cd docs
expect_same "działa z podkatalogu" "$("$SCRIPT" a || true)" "$(git rev-parse HEAD)"
cd ..

expect_code "nieznana usługa daje kod 2" 2 "$SCRIPT" nope
expect_code "brak argumentu daje kod 2" 2 "$SCRIPT"

[ "$failures" -eq 0 ] || { echo "Nieudane: $failures"; exit 1; }
echo "image-tag: wszystkie testy przeszły"
