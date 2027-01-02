#!/usr/bin/env bash
# Testy scripts/cost-guard.sh na atrapach gcloud i kubectl. Nie łączą się z Google Cloud.
set -euo pipefail

SCRIPT="$(cd "$(dirname "$0")/.." && pwd)/cost-guard.sh"
WORK="$(mktemp -d)"
trap 'rm -rf "$WORK"' EXIT
export STUB="$WORK/state" CALLS="$WORK/calls"
failures=0

mkdir -p "$WORK/bin"
# Atrapa: pliki w $STUB udają zasoby w projekcie, a pliki fail-* wymuszają błąd danej komendy.
cat > "$WORK/bin/gcloud" <<'STUB_EOF'
#!/usr/bin/env bash
echo "gcloud $*" >> "$CALLS"
fail_if() { if [ -e "$STUB/fail-$1" ]; then echo "ERROR: $1" >&2; exit 1; fi; }
show() { cat "$STUB/$1" 2>/dev/null || true; }
case "$*" in
  "container clusters list"*) fail_if clusters-list; show clusters ;;
  "container clusters get-credentials"*) fail_if get-credentials ;;
  "container clusters delete"*) fail_if clusters-delete; rm -f "$STUB/clusters" ;;
  "compute instances list"*) show instances ;;
  "compute disks list"*"users"*) fail_if orphans-list; show orphans ;;
  "compute disks list"*) show disks ;;
  "compute disks delete"*) fail_if disks-delete; rm -f "$STUB/disks" "$STUB/orphans" ;;
  "compute forwarding-rules list"*) show forwarding-rules ;;
  "compute addresses list"*) show addresses ;;
  *) echo "nieznana komenda atrapy: $*" >&2; exit 99 ;;
esac
STUB_EOF
cat > "$WORK/bin/kubectl" <<'STUB_EOF'
#!/usr/bin/env bash
echo "kubectl $*" >> "$CALLS"
echo "kubeconfig ${KUBECONFIG:-brak}" >> "$CALLS"
if [ -e "$STUB/fail-kubectl" ]; then echo "Unable to connect to the server" >&2; exit 1; fi
STUB_EOF
chmod +x "$WORK/bin/gcloud" "$WORK/bin/kubectl"
export PATH="$WORK/bin:$PATH"

reset() { rm -rf "$STUB"; mkdir -p "$STUB"; : > "$CALLS"; export GCP_PROJECT_ID=test-project; }
run() { code=0; out=$("$SCRIPT" "$@" 2>&1) || code=$?; }
ok() { echo "  ok    $1"; }
fail() { echo "  FAIL  $1"; failures=$((failures + 1)); }
expect_code() { if [ "$code" -eq "$2" ]; then ok "$1"; else fail "$1: kod $code zamiast $2; $out"; fi; }
expect_out() { if grep -qF -- "$2" <<< "$out"; then ok "$1"; else fail "$1: brak '$2' w: $out"; fi; }
refute_out() { if grep -qF -- "$2" <<< "$out"; then fail "$1: niespodziewane '$2'"; else ok "$1"; fi; }
expect_call() { if grep -qE -- "$2" "$CALLS"; then ok "$1"; else fail "$1: brak wywołania $2"; fi; }
refute_call() { if grep -qE -- "$2" "$CALLS"; then fail "$1: niespodziewane wywołanie $2"; else ok "$1"; fi; }
line_of() { grep -nE -- "$1" "$CALLS" | head -1 | cut -d: -f1 || true; }

CLEAN_MSG="Nic płatnego nie zostało"

echo "check"
reset; run check
expect_code "pusty projekt daje 0" 0
expect_out "pusty projekt: komunikat" "$CLEAN_MSG"
expect_call "zapytania dotyczą wskazanego projektu" '--project=test-project'

for kind in clusters instances disks forwarding-rules addresses; do
  reset; echo "zostawiony-$kind" > "$STUB/$kind"; run check
  expect_code "pozostałe $kind dają 1" 1
  expect_out "pozostałe $kind są na liście" "zostawiony-$kind"
done

reset; touch "$STUB/fail-clusters-list"; run check
expect_code "błąd gcloud daje 2" 2
refute_out "błąd gcloud nie udaje czystego projektu" "$CLEAN_MSG"

echo "clean"
reset; echo flash-sale > "$STUB/clusters"; echo pvc-1 > "$STUB/disks"; echo pvc-1 > "$STUB/orphans"; run clean
expect_code "pełne sprzątanie daje 0" 0
gw=$(line_of 'kubectl delete gateways'); cl=$(line_of 'clusters delete flash-sale'); dk=$(line_of 'disks delete pvc-1')
if [ "${gw:-0}" -gt 0 ] && [ "$gw" -lt "${cl:-0}" ] && [ "$cl" -lt "${dk:-0}" ]; then
  ok "kolejność: Gateway, klaster, dyski"
else
  fail "kolejność: Gateway=$gw klaster=$cl dyski=$dk"
fi
expect_call "nazwa i strefa klastra dopasowane dokładnie" 'clusters list .*--filter=name~\^flash-sale\$ AND location~\^europe-west1-b\$'
expect_call "logowanie przez endpoint DNS" 'get-credentials flash-sale .*--dns-endpoint'
refute_call "nie rusza domyślnego kubeconfig" '^kubeconfig brak$'
expect_call "tylko odłączone dyski z PVC" 'disks list .*--zones=europe-west1-b.*name~\^pvc- AND -users:\*'

for broken in kubectl get-credentials; do
  reset; echo flash-sale > "$STUB/clusters"; touch "$STUB/fail-$broken"; run clean
  expect_code "awaria $broken nie blokuje sprzątania" 0
  expect_call "awaria $broken: klaster i tak usunięty" 'clusters delete flash-sale'
done

reset; echo pvc-1 > "$STUB/disks"; echo pvc-1 > "$STUB/orphans"; run clean
expect_code "bez klastra daje 0" 0
refute_call "bez klastra nie woła kubectl" '^kubectl'
expect_call "bez klastra sprząta dyski" 'disks delete pvc-1'

reset; echo flash-sale > "$STUB/clusters"; touch "$STUB/fail-clusters-delete"; run clean
expect_code "nieudane usunięcie klastra daje 1" 1
expect_out "nieudane usunięcie klastra: klaster na liście" "flash-sale"

reset; touch "$STUB/fail-clusters-list"; run clean
expect_code "clean: błąd gcloud daje 2" 2
refute_call "clean: błąd gcloud niczego nie usuwa" ' delete '

reset; echo flash-sale > "$STUB/clusters"; touch "$STUB/fail-orphans-list"; run clean
expect_code "błąd listy dysków daje 2" 2

echo "użycie"
for args in "" "usun-wszystko"; do
  # shellcheck disable=SC2086 # pusty argument ma zniknąć
  reset; run $args
  expect_code "komenda '$args' daje 2" 2
  refute_call "komenda '$args' nie woła gcloud" '^gcloud'
done
reset; unset GCP_PROJECT_ID; run check
expect_code "brak GCP_PROJECT_ID daje 2" 2
refute_call "brak GCP_PROJECT_ID nie woła gcloud" '^gcloud'

[ "$failures" -eq 0 ] || { echo "Nieudane: $failures"; exit 1; }
echo "cost-guard: wszystkie testy przeszły"
