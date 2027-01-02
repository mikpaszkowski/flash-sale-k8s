#!/usr/bin/env bash
# Pilnuje, żeby po sesji nie zostało nic płatnego.
#
#   GCP_PROJECT_ID=... scripts/cost-guard.sh check   pokazuje, co w projekcie nadal kosztuje; niczego nie zmienia
#   GCP_PROJECT_ID=... scripts/cost-guard.sh clean   USUWA klaster razem z danymi, a potem robi check
#
# Opcjonalnie: CLUSTER_NAME (domyślnie flash-sale), CLUSTER_ZONE (domyślnie europe-west1-b).
# Kody wyjścia: 0 nic płatnego nie zostało, 1 coś zostało, 2 zła komenda albo błąd gcloud.
#
# Zakłada osobny projekt GCP na to repo: `check` patrzy na cały projekt, a `clean` usuwa w strefie klastra
# wszystkie odłączone dyski, których nazwa zaczyna się od "pvc-".
set -euo pipefail

CLUSTER_NAME="${CLUSTER_NAME:-flash-sale}"
CLUSTER_ZONE="${CLUSTER_ZONE:-europe-west1-b}"

usage() {
  echo "Użycie: GCP_PROJECT_ID=<projekt> scripts/cost-guard.sh check|clean" >&2
  exit 2
}

# Błąd gcloud nie może wyglądać jak pusta lista, dlatego każde zapytanie przerywa skrypt.
query() {
  if ! RESULT=$(gcloud "$@" --project="$GCP_PROJECT_ID" --quiet); then
    echo "BŁĄD: nie udało się sprawdzić zasobów (gcloud $1 $2). Nie wiadomo, czy coś zostało." >&2
    exit 2
  fi
}

LEFTOVERS=0
report() {
  local title=$1
  shift
  query "$@"
  if [ -n "$RESULT" ]; then
    LEFTOVERS=1
    echo "$title:"
    while IFS= read -r line; do echo "  $line"; done <<< "$RESULT"
  fi
}

check() {
  report "Klastry" container clusters list --format="value(name,location,status)"
  report "Maszyny" compute instances list --format="value(name,zone.basename(),status)"
  report "Dyski" compute disks list --format="value(name,zone.basename(),sizeGb)"
  report "Load balancery (forwarding rules)" compute forwarding-rules list --format="value(name,IPAddress)"
  report "Nieużywane adresy IP" compute addresses list --filter="status=RESERVED" --format="value(name,address)"

  if [ "$LEFTOVERS" -ne 0 ]; then
    echo "To nadal kosztuje w projekcie $GCP_PROJECT_ID."
    return 1
  fi
  echo "Nic płatnego nie zostało w projekcie $GCP_PROJECT_ID."
}

# Load balancer tworzy kontroler Gateway w klastrze. Gdy klaster zniknie pierwszy, nie ma kto go posprzątać.
# Osobny, tymczasowy KUBECONFIG, żeby nie zmieniać kontekstu kubectl osoby, która uruchamia skrypt.
delete_gateways() {
  local kubeconfig=$1
  KUBECONFIG="$kubeconfig" gcloud container clusters get-credentials "$CLUSTER_NAME" \
    --location="$CLUSTER_ZONE" --dns-endpoint --project="$GCP_PROJECT_ID" --quiet || return 1
  KUBECONFIG="$kubeconfig" kubectl delete gateways.gateway.networking.k8s.io \
    --all --all-namespaces --timeout=300s || return 1
}

clean() {
  # Wyrażenie regularne, bo operator "=" w filtrach gcloud ma w przyszłości pasować też do części nazwy.
  query container clusters list --format="value(name)" \
    --filter="name~^$CLUSTER_NAME\$ AND location~^$CLUSTER_ZONE\$"
  if [ -n "$RESULT" ]; then
    echo "Usuwam obiekty Gateway..."
    local kubeconfig
    kubeconfig=$(mktemp)
    delete_gateways "$kubeconfig" ||
      echo "UWAGA: nie udało się usunąć obiektów Gateway, load balancer może zostać. Usuwam klaster mimo to." >&2
    rm -f "$kubeconfig"

    echo "Usuwam klaster $CLUSTER_NAME..."
    gcloud container clusters delete "$CLUSTER_NAME" --location="$CLUSTER_ZONE" \
      --project="$GCP_PROJECT_ID" --quiet ||
      echo "BŁĄD: nie udało się usunąć klastra." >&2
  fi

  # GKE zostawia dyski utworzone przez PVC po usunięciu klastra.
  query compute disks list --zones="$CLUSTER_ZONE" --filter="name~^pvc- AND -users:*" --format="value(name)"
  local disk
  for disk in $RESULT; do
    echo "Usuwam dysk $disk..."
    gcloud compute disks delete "$disk" --zone="$CLUSTER_ZONE" --project="$GCP_PROJECT_ID" --quiet ||
      echo "BŁĄD: nie udało się usunąć dysku $disk." >&2
  done

  check
}

[ -n "${GCP_PROJECT_ID:-}" ] || usage
case "${1:-}" in
  check) check ;;
  clean) clean ;;
  *) usage ;;
esac
