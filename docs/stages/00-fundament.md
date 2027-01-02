# Etap 0 — Fundament

## Cel

Po tym etapie jedna komenda stawia pusty klaster GKE, druga usuwa go razem ze wszystkim, co kosztuje, a CI wypycha
obrazy do Artifact Registry bez żadnego klucza zapisanego w GitHubie.

Aplikacji jeszcze tu nie wdrażamy. To etap o Terraformie, tożsamości i kosztach. Wszystkie następne zakładają, że
klaster można bez żalu skasować i postawić od nowa.

## Zanim zaczniesz

**Konto i projekt**

- Konto próbne wystarcza na etapy 0–4, a Google nie obciąży karty, dopóki nie zamienisz go na płatne. Ma dwa
  ograniczenia: nie można zwiększyć limitów (quota), a kredyt 300 $ wygasa 90 dni od rejestracji. Przed etapem 5
  trzeba wybrać: konto płatne albo mniejsza skala.
- Użyj projektu GCP, w którym nie ma i nie będzie nic innego. `scripts/cost-guard.sh` ogląda cały projekt i usuwa
  w nim odłączone dyski `pvc-*`.
- Terraform loguje się osobno od `gcloud`: uruchom `gcloud auth application-default login`.

**Narzędzia**

| Narzędzie | Wersja | Uwagi |
|---|---|---|
| Terraform | aktualna 1.x (w grudniu 2026: 1.17) | `brew install hashicorp/tap/terraform` |
| kubectl | najwyżej jedna wersja minor różnicy względem klastra | `brew install kubernetes-cli` |
| Helm | 4.x | potrzebny od etapu 1 |
| gcloud | aktualna | `gcloud components install gke-gcloud-auth-plugin` |

Po instalacji sprawdź `which -a terraform kubectl`: starsza kopia w `/usr/local/bin` może przesłaniać nową.

**Limity (quota)**

Węzły to `e2-standard-4`, po 4 vCPU. Na start działają trzy (12 vCPU), w etapie 4 do sześciu (24 vCPU), a pełna skala
etapów 5 i 7 to nawet 15 (60 vCPU). Sprawdź limity, zanim zaczniesz:

```bash
gcloud services enable compute.googleapis.com
gcloud compute regions describe europe-west1 --flatten="quotas[]" \
  --format="table(quotas.metric,quotas.limit,quotas.usage)" | grep -E "^(CPUS|E2_CPUS|PREEMPTIBLE_CPUS|SSD_TOTAL_GB) "
gcloud compute project-info describe --flatten="quotas[]" \
  --format="table(quotas.metric,quotas.limit,quotas.usage)" | grep CPUS_ALL_REGIONS
```

Limity się nakładają i wygrywa najniższy. Typowe wartości konta próbnego to `E2_CPUS` 24, `CPUS_ALL_REGIONS` 32
i `SSD_TOTAL_GB` 500, czyli najwyżej sześć takich węzłów naraz. Gdy `PREEMPTIBLE_CPUS` wynosi 0, węzły Spot korzystają
ze zwykłego limitu.

Policz też dyski: ile GB zajmą dyski startowe sześciu węzłów przy domyślnym rozmiarze i ile zostanie na wolumeny?

## Co budujesz

### Warstwa stała: `infra/terraform/foundation`

Powstaje raz, nie jest usuwana i prawie nic nie kosztuje.

- włączone API potrzebne w projekcie
- bucket na stan Terraforma (dla obu warstw)
- repozytorium Docker w Artifact Registry z polityką czyszczenia (np. 10 ostatnich wersji obrazu)
- Workload Identity Federation dla GitHub Actions i dwa konta usług: dla CI i dla bezpiecznika
- alert budżetowy: równowartość 50 $ miesięcznie w walucie konta rozliczeniowego, progi 50, 90 i 100 %

### Warstwa sesji: `infra/terraform/cluster`

Powstaje na początku sesji i znika na jej końcu.

- własna sieć VPC z podsiecią, węzły bez publicznych adresów IP, Cloud NAT
- GKE Standard, strefowy, kanał Regular, z włączonymi Gateway API i Workload Identity
- wyłączony Managed Service for Prometheus (w etapie 2 stawiasz własny monitoring)
- cztery pule węzłów:

| Pula | Maszyny | Liczba | Taint |
|---|---|---|---|
| `system` | e2-standard-4, on-demand | 1 | — |
| `data` | e2-standard-4, on-demand | 1 | tak |
| `apps` | e2-standard-4, Spot | 1 | — |
| `loadgen` | e2-standard-4, Spot | 0 | tak |

## Kontrakt z CI

Workflow i skrypty w tym repo oczekują dokładnie tych nazw:

| Co | Wartość |
|---|---|
| region / strefa | `europe-west1` / `europe-west1-b` |
| klaster | `flash-sale` |
| repozytorium Artifact Registry | `flash-sale` |

Oraz zmiennych w repo GitHub (*Settings → Secrets and variables → Actions → Variables* albo `gh variable set`):

| Zmienna | Wartość |
|---|---|
| `GCP_PROJECT_ID` | identyfikator projektu |
| `GCP_WIF_PROVIDER` | pełna nazwa providera, `projects/<numer>/locations/global/workloadIdentityPools/…/providers/…` |
| `GCP_CI_SERVICE_ACCOUNT` | e-mail konta usługi CI |
| `GCP_COST_GUARD_SERVICE_ACCOUNT` | e-mail konta usługi bezpiecznika |

To nie są sekrety, ale repo jest publiczne: identyfikator projektu i adresy kont usług będą widoczne w logach CI.
Dopóki zmiennych nie ma, CI tylko buduje i testuje, a bezpiecznik się pomija.

**Uprawnienia kont usług**

| Konto | Musi umieć | Nie powinno umieć |
|---|---|---|
| CI | wypchnąć i odczytać obraz w repozytorium `flash-sale` | niczego poza tym repozytorium |
| bezpiecznik | odczytać i usunąć klaster; usunąć obiekty Gateway w klastrze; wylistować maszyny, dyski, adresy i forwarding rules; usunąć dysk | tworzyć zasobów, zmieniać uprawnień |

Bezpiecznik łączy się z klastrem z serwerów GitHuba przez
[endpoint DNS](https://docs.cloud.google.com/kubernetes-engine/docs/how-to/latest/network-isolation), więc klaster musi
mieć go włączonego dla ruchu z zewnątrz.

## Pytania po drodze

Warto znać odpowiedź, zanim uznasz etap za skończony.

1. Bucket na stan tworzy Terraform, a Terraform potrzebuje bucketu na stan. Jak z tego wyjść?
2. Po czym GCP poznaje, że token przyszedł z tego repo, a nie z dowolnego innego na GitHubie? Co się stanie, gdy
   ktoś przejmie zwolnioną nazwę konta albo repo?
3. Czy pull request z cudzego forka może dostać token do Twojego projektu? A inna gałąź niż `main`?
4. Węzły nie mają publicznych adresów. Którędy pobiorą obraz z Artifact Registry, a którędy z Docker Huba?
5. Jakim kontem usługi posługują się węzły i czy może ono czytać Twoje obrazy?
6. Co dokładnie robi alert budżetowy, gdy próg zostanie przekroczony? Czy zadziała, gdy koszty pokrywa kredyt?
7. Bezpiecznik usunął klaster w nocy, poza Terraformem. Co pokaże rano `terraform plan`?

<details>
<summary>Podpowiedzi: gdzie najczęściej coś nie działa</summary>

- Nowe pule i providery WIF oraz uprawnienia zaczynają działać z opóźnieniem do 5 minut.
- W warunku providera używaj numerycznych `repository_id` i `repository_owner_id`, a nie nazw. Znajdziesz je przez
  `gh api repos/<właściciel>/<repo>`. Uzasadnienie:
  [Security Considerations](https://github.com/google-github-actions/auth/blob/main/docs/SECURITY_CONSIDERATIONS.md).
- `terraform destroy` może odmówić usunięcia klastra. Sprawdź `deletion_protection`.
- Domyślna pula węzłów, którą GKE tworzy razem z klastrem, to piąta pula, za którą płacisz.
- Budżet w Terraformie wymaga uprawnień na koncie rozliczeniowym, a nie tylko w projekcie.
- `ImagePullBackOff` przy działającym CI prawie zawsze oznacza uprawnienia węzłów, a nie CI.

</details>

## Kryterium zaliczenia

Ustaw `export GCP_PROJECT_ID=<projekt>` i przejdź po kolei.

**1. Klaster powstaje w mniej niż 15 minut.**

```bash
time terraform -chdir=infra/terraform/cluster apply
gcloud container clusters get-credentials flash-sale --location=europe-west1-b --dns-endpoint --project="$GCP_PROJECT_ID"
kubectl get nodes -L cloud.google.com/gke-nodepool   # po jednym węźle w system, data i apps
```

**2. CI wypycha obraz bez kluczy.** Po ustawieniu zmiennych uruchom CI ręcznie, a dobuduje brakujące obrazy:

```bash
gh workflow run ci.yml --ref main
gh run watch
gcloud artifacts docker images list "europe-west1-docker.pkg.dev/$GCP_PROJECT_ID/flash-sale" --include-tags
scripts/image-tag.sh payment-provider-mock   # ten sam tag co na liście
```

**3. Klaster umie ten obraz pobrać.**

```bash
kubectl run mock --image="europe-west1-docker.pkg.dev/$GCP_PROJECT_ID/flash-sale/payment-provider-mock:$(scripts/image-tag.sh payment-provider-mock)"
kubectl wait --for=condition=Ready pod/mock --timeout=2m
kubectl delete pod mock
```

**4. Bezpiecznik naprawdę usuwa klaster.** Lepiej sprawdzić to teraz niż pierwszej nocy, gdy będzie potrzebny:

```bash
gh workflow run cost-guard.yml --ref main
gh run watch
```

Po zielonym przebiegu klastra nie ma. Postaw go znowu przez `terraform apply`, to też część sprawdzianu.

**5. `destroy` sprząta wszystko.**

```bash
terraform -chdir=infra/terraform/cluster destroy
scripts/cost-guard.sh check   # „Nic płatnego nie zostało”
```

## Sprzątanie i koszty

Każdą sesję kończą dwie komendy z punktu 5. Warstwa `foundation` zostaje.

- Klaster z trzema węzłami kosztuje orientacyjnie 0,6–1 $ za godzinę. Opłatę za zarządzanie pokrywa darmowy limit
  GKE, który wystarcza na jeden klaster strefowy.
- Od etapu 1 pojawią się wolumeny. **GKE nie usuwa ich dysków razem z klastrem**, dlatego po `destroy` zawsze uruchom
  `check`. Gdy coś zostało, pomoże `scripts/cost-guard.sh clean`. Uwaga: `clean` usuwa też działający klaster.
- Bezpiecznik działa codziennie o 1:07 czasu polskiego i usuwa klaster także wtedy, gdy ktoś jeszcze pracuje. Nie
  usuwa VPC ani Cloud NAT, więc rano i tak wykonaj `destroy`.
- Nie polegaj na nim w pełni. GitHub może pominąć zaplanowany przebieg, a po 60 dniach bez aktywności w publicznym repo
  wyłącza harmonogram. Po dłuższej przerwie sprawdź `gh workflow list --all`.

## Gdy utkniesz

Opisz w rozmowie, co widać i co już zostało sprawdzone. Najpierw dostaniesz pytania naprowadzające, a gotowe
rozwiązanie tylko na wyraźną prośbę.
