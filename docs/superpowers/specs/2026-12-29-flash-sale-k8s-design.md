# flash-sale-k8s — projekt systemu do nauki Kubernetesa

Data: 2026-12-29 · Status: przyjęty do realizacji 2026-12-30

Oznaczenia: **(właściciel)** — decyzja podjęta przez właściciela w rozmowie; **(Claude)** — decyzja Claude'a,
do skorygowania przez właściciela.

## 1. Po co to jest

Właściciel chce zdobyć praktyczną wiedzę o Kubernetesie — skalowaniu, architekturze, budowaniu rozwiązań na k8s —
a przy okazji nauczyć się Kafki oraz Spring Boot / Spring Cloud. Nauka ma się odbywać na realistycznym systemie,
w którym problemy z peakami ruchu wynikają z samej domeny, a nie są doklejone na siłę.

System: **sprzedaż biletów typu „flash sale”**. Sprzedaż wydarzenia startuje o znanej godzinie, ruch rośnie ~50×
w ciągu minuty, tysiące klientów walczą o te same miejsca, a za rezerwacją idą płatności i generowanie biletów.

Podział pracy **(właściciel)**:

- **Claude** pisze kod aplikacji (usługi Spring), scenariusze obciążenia (k6), pipeline CI i opisy etapów.
- **Właściciel** buduje całą infrastrukturę — Terraform, manifesty k8s, Helm, konfigurację Kafki/Postgresa/Redisa,
  autoskalowanie, monitoring — etapami, z pomocą Claude'a w rozmowie.

Model nauki w każdym etapie: naiwna konfiguracja → scenariusz obciążenia ją psuje → diagnoza → poprawka →
mierzalne kryterium zaliczenia.

## 2. Cele, nie-cele, anty-cele

**Cele**

- Każdy z etapów 0–9 kończy się infrastrukturą zbudowaną przez właściciela i zaliczonym, mierzalnym kryterium.
- Kryterium końcowe: scenariusz `flash-sale` (×50, ~2 500 RPS na wejściu w 60 s) przechodzi z p95 odczytów
  katalogu < 300 ms, odsetkiem 5xx < 1 %, zerem zgubionych zamówień (każde opłacone zamówienie ma bilet),
  zerem miejsc sprzedanych dwa razy i kosztem sesji ćwiczeń < 5 $. Liczby są wstępne — kalibrowane po pierwszych
  pomiarach tak, by były osiągalne w budżecie **(Claude)**.
- Praktyka k8s: HPA, KEDA, Cluster Autoscaler, PDB, PriorityClass, probe'y, requests/limits, StatefulSety
  i operatory (Strimzi, CloudNativePG), Gateway API, RBAC, Workload Identity, Terraform, Helm.
- Praktyka Spring Cloud: Gateway, Stream (Kafka), Circuit Breaker (Resilience4j), Kubernetes (konfiguracja z ConfigMap).

**Nie-cele**

- Frontend/UI — ruch generuje k6 przez API.
- Prawdziwe płatności, prawdziwe maile, prawdziwe logowanie użytkowników.
- Eureka, Spring Cloud Config Server, Spring Cloud LoadBalancer, OpenFeign — ich rolę pełni Kubernetes
  (Service/DNS, ConfigMap) albo nie są potrzebne **(właściciel)**.
- Uruchamianie usług lokalnie **(właściciel)**. Lokalnie tylko narzędzia i opcjonalnie testy.
- Multi-region, service mesh, produkcyjne utwardzanie bezpieczeństwa.
- Trwałość danych między sesjami — każda sesja zaczyna od świeżego seeda **(Claude)**.

**Anty-cele** (porażka, nawet jeśli system działa)

- Rozwiązania podane z góry — jeśli właściciel nie musi niczego diagnozować, projekt nie spełnia swojej roli.
- Niespodziewany rachunek — klaster zostawiony na noc, brak alertu.
- Większość czasu idzie na logikę biznesową zamiast na k8s, Kafkę i Spring Cloud.
- Problemy sztuczne (`sleep()` w kodzie) zamiast wynikających z realnych mechanizmów. Wyjątek: zewnętrzny operator
  płatności jest z definicji symulatorem z pokrętłami.

## 3. Ograniczenia

- Google Cloud **(właściciel)**. `gcloud` jest zainstalowany i zalogowany; projekt GCP jeszcze nie istnieje / nie jest ustawiony.
- Repo publiczne: `github.com/mikpaszkowski/flash-sale-k8s`. Żadnych sekretów ani kluczy kont usług w repo;
  CI loguje się do GCP przez Workload Identity Federation. Commity z adresem GitHub noreply (ustawione w repo).
- Lokalnie: macOS, Docker, kubectl, Terraform, gcloud, gh, Maven, JDK 21. Do doinstalowania: JDK 25, Helm.
- W okresie próbnym GCP nie można wnioskować o zwiększenie limitów (quota), a bazowy klaster to 12 vCPU. Od etapu 0
  konto rozliczeniowe musi być płatne; niewykorzystany kredyt 300 $ przechodzi na konto płatne, ale wygasa 90 dni od
  rejestracji okresu próbnego.
- Domyślne limity CPU (quota) nowego projektu mogą być niższe niż maksymalny rozmiar klastra z etapów 5 i 7 —
  sprawdzenie i ewentualny wniosek o zwiększenie są częścią etapu 0.

## 4. Rozważone podejścia

| Decyzja | Rozważane | Wybór | Dlaczego |
|---|---|---|---|
| Domena | flash sale biletów | flash sale | peaki, rywalizacja o te same zasoby, praca asynchroniczna i awarie kaskadowe wynikają z natury domeny |
| Środowisko | lokalnie (kind) / chmura / lokalnie na co dzień + chmura na sesje | GCP, nic lokalnie **(właściciel)** | właściciel nie chce usług lokalnie; chmura daje prawdziwe skalowanie węzłów, LB i dyski |
| Podział pracy | Claude wszystko / właściciel wszystko / Claude aplikacja + właściciel infra | Claude aplikacja + właściciel infra **(właściciel)** | najkrótsza droga do problemów k8s, bez tygodni pisania logiki biletów |
| Stos aplikacji | — | Spring Boot + Spring Cloud **(właściciel)** | właściciel chce się nauczyć Spring Cloud |
| Zakres Spring Cloud | klasycznie (Eureka, Config Server) / tylko to, czego k8s nie daje / klasycznie → migracja | tylko to, czego k8s nie daje **(właściciel)** | bez dublowania warstw; tak buduje się systemy na k8s |
| Komunikacja asynchroniczna | ogólna kolejka / Kafka | Kafka **(właściciel)** | właściciel chce się nauczyć Kafki; dobrze pokazuje granice skalowania konsumentów |
| Klaster | GKE Autopilot / GKE Standard | GKE Standard, strefowy **(Claude)** | Autopilot ukrywa węzły — nie da się ćwiczyć node pooli ani Cluster Autoscalera; strefowy mieści się w darmowym limicie GKE |
| Kafka/Postgres/Redis | usługi zarządzane GCP / w klastrze | w klastrze **(Claude)** | utrzymanie usług stanowych to najtrudniejsza część k8s; zarządzana Kafka kosztuje wielokrotnie więcej |
| Płatność | w pełni asynchroniczna / autoryzacja synchroniczna przy checkoucie + obciążenie asynchroniczne | autoryzacja synchroniczna + obciążenie asynchroniczne **(Claude)** | tak działają płatności kartą; prawdziwa zależność synchroniczna jest potrzebna do lekcji o kaskadzie awarii (etap 8), a asynchroniczne obciążenie zostawia lekcję o lagu (etap 7) |

## 5. Architektura

### 5.1 Usługi (pisze Claude)

```
 k6 (k6-operator, pula loadgen)
        │ HTTP
        ▼
 GKE Gateway (Gateway API, L7 LB)
        │
        ▼
     gateway ───────────────────────────── Redis (limity zapytań, poczekalnia, cache)
      │     │
      │     ▼
      │   reservation-service ──HTTP──► payment-service ──HTTP──► payment-provider-mock
      │   (Postgres)         autoryzacja (Postgres)    autoryzacja,
      ▼                                                obciążenie (capture)
   catalog-service                       ticket-service ──SMTP──► Mailpit
   (Postgres, Redis)                     (Postgres, PDF)

  ═══════════════ Kafka — zdarzenia między usługami (§5.3) ═══════════════
```

| Usługa | Rola | Zależności | Czego uczy |
|---|---|---|---|
| `gateway` | Spring Cloud Gateway (WebFlux): routing, limit zapytań (RequestRateLimiter na Redisie), poczekalnia (własny filtr na Redisie) | Redis | skalowanie warstwy wejściowej, ochrona przed przeciążeniem, boty |
| `catalog-service` | wydarzenia i dostępność miejsc (projekcja budowana z `inventory.changed`) | Postgres (`catalog`), Redis, Kafka | dużo odczytów, cache, cache stampede przy starcie sprzedaży, spójność ostateczna |
| `reservation-service` | miejsca, rezerwacje z czasem wygaśnięcia, zamówienia, outbox, audyt niezmienników | Postgres (`reservation`), Kafka, `payment-service` (HTTP) | rywalizacja o te same rekordy, pule połączeń, zadania cykliczne w wielu replikach, kaskada przez wywołanie synchroniczne |
| `payment-service` | autoryzacja (synchronicznie, przy checkoucie) i obciążenie (asynchronicznie, z Kafki) | Postgres (`payment`), Kafka, `payment-provider-mock` (HTTP) | circuit breaker, timeouty, bulkhead, ponowienia z kluczem idempotencji, skalowanie po lagu |
| `ticket-service` | generuje PDF biletu, zapisuje bilet, wysyła mail | Kafka, Postgres (`ticket`), SMTP (Mailpit) | praca ciężka dla CPU, skalowanie po lagu, DLQ, idempotencja |
| `payment-provider-mock` | udawany operator płatności (`/authorize`, `/capture`, oba z kluczem idempotencji); opóźnienie, odsetek błędów i przerwa sterowane przez API admina, osobno dla każdego endpointu | — | awarie zależności zewnętrznych |

Przepływ zakupu:

1. Klient przegląda wydarzenia i dostępność → `catalog-service`.
2. `POST /api/reservations` → `reservation-service` blokuje miejsca na 10 min (rezerwacja z `expiresAt`) i zapisuje
   w outboxie `inventory.changed`.
3. `POST /api/reservations/{id}/checkout` → `reservation-service` **synchronicznie** woła `payment-service`
   (`POST /authorizations`, klucz idempotencji = id rezerwacji), który synchronicznie woła operatora (`/authorize`).
   - Sukces → zamówienie `AUTHORIZED`, miejsca przypisane do zamówienia; **zegar 10 min się zatrzymuje** —
     autoryzowane zamówienie nigdy nie traci miejsc przez wygaśnięcie. W outboxie `orders.authorized`. Odpowiedź `202 {orderId}`.
   - Odmowa → `402`; błąd albo timeout → `503`/`504`. W obu przypadkach rezerwacja trwa do wygaśnięcia
     i klient może ponowić checkout.
4. `payment-service` konsumuje `orders.authorized`, obciąża kartę u operatora (`/capture`), publikuje
   `payments.completed` albo `payments.failed`.
5. `reservation-service` konsumuje `payments.*`: sukces → miejsca `SOLD`, zamówienie `PAID`; porażka → zwolnienie
   miejsc, `PAYMENT_FAILED`; w obu przypadkach `inventory.changed`.
6. `ticket-service` konsumuje `payments.completed`: PDF, zapis, mail, `tickets.issued` → `reservation-service`
   ustawia `TICKET_ISSUED`. Bilet zawsze dotyczy miejsca, które od autoryzacji należy do zamówienia, więc późna
   płatność nie może dać biletu na odsprzedane miejsce.
7. Zadanie cykliczne w `reservation-service` zwalnia wygasłe rezerwacje — tylko te bez udanej autoryzacji
   (`EXPIRED`, `inventory.changed`).

Każda usługa ma własną bazę w jednym klastrze Postgresa (CloudNativePG) **(Claude)** — granice danych jak
w mikroserwisach, bez kosztu wielu klastrów.

### 5.2 API (zarys)

- `GET /api/events`, `GET /api/events/{id}`, `GET /api/events/{id}/availability` — catalog
- `POST /api/reservations` z `{eventId, seatIds[]}` albo `{eventId, sectionId, quantity}` („najlepsze dostępne”)
  → `201` (rezerwacja z `expiresAt`) / `409` (zajęte)
- `GET /api/reservations/{id}` → `HELD | CHECKED_OUT | EXPIRED`
- `POST /api/reservations/{id}/checkout` → `202 {orderId}` / `402` (odmowa) / `503`, `504` (operator niedostępny)
- `GET /api/orders/{id}` → `AUTHORIZED | PAID | TICKET_ISSUED | PAYMENT_FAILED`
- `GET /api/queue/{eventId}` → pozycja w kolejce albo token wejścia (gdy poczekalnia włączona)
- Identyfikacja klienta: nagłówek `X-Client-Id`, bez prawdziwego logowania — wystarcza do limitów per klient
  i symulacji botów **(Claude)**.
- Admin mocka: `POST /admin/behavior` (`latency p50/p99`, `errorRate`, `outage`); dostępny tylko wewnątrz klastra.
  Ustawienia żyją w pamięci procesu, więc mock działa w jednej replice **(Claude)**.
- Audyt: `GET /admin/audit` w `reservation-service` — sprawdza niezmienniki (§5.8).

### 5.3 Zdarzenia Kafki

| Topic | Producent | Konsumenci |
|---|---|---|
| `orders.authorized` | reservation (outbox) | payment |
| `payments.completed` | payment | reservation, ticket |
| `payments.failed` | payment | reservation |
| `tickets.issued` | ticket | reservation |
| `inventory.changed` | reservation (outbox) | catalog |
| `<topic>.dlq` | binder Spring Cloud Stream | podgląd / ręczne ponowienie |

- Format JSON, wspólne klasy zdarzeń w module `libs/common-events`. Bez Schema Registry (opcja w etapie 9) **(Claude)**.
- Klucz partycji to przełącznik `eventId | orderId`. Domyślny `eventId` celowo daje gorącą partycję przy jednym
  popularnym wydarzeniu — to jedna z lekcji etapu 7.
- Konsumenci są idempotentni (tabela przetworzonych identyfikatorów zdarzeń / naturalne klucze), bo ponowienia
  i rebalancing dają duplikaty.
- Outbox: tabela w bazie `reservation` + publikator w tej samej usłudze (polling z `FOR UPDATE SKIP LOCKED`),
  bez Debezium **(Claude)**.

### 5.4 Zasada: mechanizmy są w kodzie, domyślnie naiwne

Kod zawiera wszystkie mechanizmy potrzebne w etapach, ale domyślna konfiguracja jest naiwna albo wyłączona.
Właściciel steruje nimi wyłącznie konfiguracją (ConfigMap / zmienne środowiskowe), bez pisania Javy; może czytać kod,
żeby zrozumieć, co się dzieje. Spring Cloud Kubernetes przeładowuje część ustawień bez restartu (wymaga RBAC,
które pisze właściciel) **(Claude)**.

**Twarde niezmienniki — prawdziwe w każdej konfiguracji** **(Claude)**:

- miejsce nigdy nie jest sprzedane dwa razy (ostatnia linia obrony: ograniczenie unikalności w bazie `reservation`;
  audyt dodatkowo sprawdza, że na jedno miejsce nie ma dwóch biletów w bazie `ticket`);
- autoryzowane zamówienie nigdy nie traci miejsc przez wygaśnięcie.

**Dostarczanie wiadomości w konfiguracji naiwnej jest zawodne tak samo jak domyślne ustawienia frameworka**
**(Claude)**. Spring Cloud Stream po kilku nieudanych próbach pomija wiadomość i ją loguje — np. przy błędach
połączeń z bazą w etapie 6 opłacone zamówienie może zostać bez biletu. To realny, często spotykany problem, a nie
sztuczny: audyt (§5.8) wykrywa go od etapu 1, ale „zero zgubionych biletów” jest kryterium zaliczenia dopiero od
etapu 7. Producent Kafki ma bezpieczne ustawienia domyślne (`acks=all`, idempotencja) i nie jest przełącznikiem.

| Przełącznik | Domyślnie | Etap |
|---|---|---|
| JVM: flagi pamięci, AOT cache | domyślne ustawienia JVM | 3, 4, 9 |
| strategia blokowania miejsc: `optimistic` / `pessimistic` / `skip-locked` | `optimistic` (wersjonowanie + ponowienia → burze ponowień) | 6 |
| rozmiar puli połączeń (Hikari) | domyślny (10 na pod) | 6 |
| cache dostępności: `none` / `ttl` / `ttl-coalescing` | `none` | 6 |
| blokada zadania cyklicznego (ShedLock) | wyłączona — każda replika uruchamia zadanie | 6 |
| klucz partycji Kafki | `eventId` | 7 |
| współbieżność konsumentów, `max.poll.records`, strategia rebalancingu | domyślne | 7 |
| ponowienia + DLQ konsumentów | domyślne Spring Cloud Stream (kilka prób, potem wiadomość pominięta), DLQ wyłączone | 7 |
| limit zapytań w gateway (per `X-Client-Id`) | wyłączony | 8 |
| poczekalnia (wpuszczanie N klientów/s) | wyłączona | 8 |
| timeout, retry, circuit breaker i bulkhead na ścieżce autoryzacji (reservation → payment → operator) oraz przy capture | wyłączone: brak timeoutu, wspólna pula wątków Tomcata | 8 |

### 5.5 Szczegóły techniczne aplikacji (Claude)

- **Java 25 (LTS)** — ze względu na AOT cache z JDK 24/25 (krótszy start JVM), porównywany w etapach 4 i 9.
- Najnowszy stabilny Spring Boot i zgodny release train Spring Cloud — wersje ustalane na starcie implementacji.
- Maven multi-module: `services/<usługa>`, `libs/common-events`.
- `gateway` w wariancie WebFlux (RequestRateLimiter z Redisem jest dostępny w tym wariancie); pozostałe usługi
  Spring MVC.
- Actuator z grupami health `liveness`/`readiness` i endpointem Prometheusa; Micrometer; tracing przez
  OpenTelemetry (OTLP) z propagacją kontekstu przez Kafkę.
- Graceful shutdown po stronie Springa włączony (domyślne w Boot); `preStop` i probe'y to już strona k8s (właściciel).
- Migracje schematów: Flyway przy starcie usługi.
- Seed danych: profil `seed` usług uruchamiany przez właściciela jako k8s Job — kilka wydarzeń, w tym jedno „gorące”
  z 50 000 miejsc w sektorach.
- Obrazy: Dockerfile multi-stage na usługę (jawne flagi JVM, łatwo dodać AOT cache i wariant native).
- Testy: jednostkowe + integracyjne z Testcontainers (Postgres, Kafka, Redis) w CI; lokalnie opcjonalnie.
- Test end-to-end w CI: wszystkie 6 usług + zależności w Docker Compose na runnerze GitHub Actions, krótki
  przepływ zakupu i audyt. Błędy aplikacji wychodzą w CI, a nie dopiero w etapie 1 właściciela. Docker Compose,
  a nie kind, żeby CI nie zawierało gotowych manifestów k8s, które ma napisać właściciel **(Claude)**.

### 5.6 Infrastruktura — kształt docelowy (buduje właściciel)

To opis celu, do którego prowadzą etapy; właściciel dochodzi do niego stopniowo, a opisy etapów go prowadzą.

- Region `europe-west1`, strefa `europe-west1-b`, jeden dedykowany projekt GCP **(Claude)**.
- Terraform w dwóch warstwach **(Claude)**:
  - `infra/terraform/foundation` — stała, tania, nieusuwana: włączone API, bucket na stan Terraforma,
    Artifact Registry z polityką czyszczenia (np. 10 ostatnich tagów na obraz), Workload Identity Federation dla
    GitHub Actions, alert budżetowy, uprawnienia dla bezpiecznika (§5.7).
  - `infra/terraform/cluster` — efemeryczna, stawiana na sesję: VPC i podsieć, Cloud NAT (węzły prywatne),
    GKE Standard strefowy (kanał Regular, Gateway API, Workload Identity, Managed Service for Prometheus wyłączony,
    bo dublowałby kube-prometheus-stack i kosztował), node poole.
- Node poole na start (zmieniane w trakcie nauki) **(Claude)**:

| Pula | Maszyny | Liczba | Przeznaczenie |
|---|---|---|---|
| `system` | e2-standard-4, on-demand | 1 | operatory (Strimzi, CNPG, KEDA), monitoring, Mailpit |
| `data` | e2-standard-4, on-demand, taint | 1 (etap 7: 3) | Kafka, Postgres, Redis |
| `apps` | e2-standard-4, Spot | 1–8 (autoskalowanie od etapu 5) | usługi Spring |
| `loadgen` | e2-standard-4, Spot, taint | 0–3 | runnery k6 |

- W klastrze (Helm / manifesty): Strimzi (Kafka w trybie KRaft, KafkaNodePool), CloudNativePG (+ Pooler/PgBouncer
  w etapie 6), Redis jako własny StatefulSet (bez chartów Bitnami — od 2025 r. ich darmowe obrazy nie są normalnie
  aktualizowane), KEDA, kube-prometheus-stack, Grafana Tempo, k6-operator, Mailpit, chart Helm dla usług aplikacji
  pisany przez właściciela.
- Logi: Cloud Logging (domyślne w GKE, darmowy limit wystarcza) **(Claude)**.
- Każda sesja zaczyna od seeda, więc dane można kasować. Dyski utworzone przez PVC **nie** znikają razem z klastrem
  (GKE je zostawia i nalicza za nie opłaty) — sprzątanie sesji usuwa je jawnie, a `scripts/cost-guard.sh check`
  pokazuje, czy coś zostało.
- Do końca etapu 1 jedna komenda (skrypt/Makefile właściciela) stawia całość od zera i jedna ją sprząta.
  W etapie 9 może to przejąć Argo CD.

### 5.7 CI i bezpiecznik kosztów (pisze Claude)

- GitHub Actions: na PR i push do `main` — build i testy; na `main` — budowa obrazów zmienionych usług i push do
  Artifact Registry. Tag = SHA ostatniego commita, który zmienił daną usługę (`scripts/image-tag.sh <usługa>`); obraz
  powstaje, gdy tego tagu nie ma jeszcze w rejestrze, więc nieudany przebieg CI naprawia się przy następnym
  **(Claude)**. Logowanie przez Workload Identity Federation; identyfikator projektu, providera WIF i dwóch kont usług
  (CI, bezpiecznik) jako zmienne repo GitHub.
- Wdrożenie do klastra robi właściciel (`helm upgrade`), nie CI — wdrożenie jest częścią nauki **(Claude)**.
- Nocny bezpiecznik: zaplanowany workflow (01:00 czasu polskiego) — jeśli klaster istnieje, usuwa najpierw zasoby
  Gateway (żeby nie zostały osierocone load balancery), potem klaster, na końcu odłączone dyski `pvc-*`. Jeśli coś
  płatnego mimo to zostanie, workflow kończy się błędem. Terraform przy następnym `apply` zauważy brak klastra
  i postawi go od nowa **(Claude)**.
- Ograniczenia bezpiecznika: GitHub może opóźnić albo pominąć zaplanowany przebieg, a w publicznym repo wyłącza
  harmonogramy po 60 dniach bez aktywności. To druga linia obrony; pierwszą jest sprzątanie po każdej sesji.

### 5.8 Ruch i scenariusze (pisze Claude)

- k6 przez k6-operator (`TestRun`), runnery na puli `loadgen`, wyniki do Prometheusa (remote write) → Grafana.
- Profil klienta: przegląd wydarzeń → dostępność → rezerwacja → checkout → odpytywanie statusu zamówienia;
  ~80 % ruchu to odczyty.
- Ruch bazowy ~50 RPS; `flash-sale`: ~2 500 RPS w 60 s. Wartości parametryzowane.
- Scenariusze: `baseline`, `rolling-deploy` (ruch w trakcie `helm upgrade`), `soak` (30 min), `flash-sale`,
  `bot-attack` (mało klientów, bardzo dużo zapytań, omijanie poczekalni), `slow-payments` (zmienia zachowanie
  mocka w trakcie testu), `broker-failure` i `spot-preemption` (ruch + instrukcja, co i kiedy zabić).
- Po każdym scenariuszu audyt (skrypt łączący `/admin/audit` z `reservation-service` i `ticket-service`):
  - zawsze wymagane: żadne miejsce sprzedane dwa razy, najwyżej jeden bilet na miejsce, żadne autoryzowane
    zamówienie bez miejsc;
  - raportowane od etapu 1, wymagane od etapu 7: każde opłacone zamówienie ma bilet, brak zamówień `AUTHORIZED`
    starszych niż 5 min po zakończeniu ruchu (poza czasem celowej awarii operatora).

### 5.9 Etapy nauki

Opis etapu: `docs/stages/NN-nazwa.md` — cel; co budujesz; wymagania; scenariusz do uruchomienia; czego szukać
(objawy, dashboardy); pytania naprowadzające; kryterium zaliczenia; sprzątanie. Rozwiązania tylko na prośbę,
nie w repo **(właściciel)**.

Kalibracja: Claude nie uruchamia niczego na koncie GCP właściciela. Progi i siła ruchu są ustalane w sesjach
właściciela; jeśli etap się nie psuje albo nie da się go zaliczyć, poprawiamy scenariusz. To wariant bez dodatkowych
kosztów, przyjęty domyślnie; właściciel może go zmienić **(Claude)**.

| # | Etap | Co buduje właściciel | Co się psuje | Kryterium zaliczenia |
|---|---|---|---|---|
| 0 | Fundament | obie warstwy Terraforma, node poole, Artifact Registry, WIF, alert budżetowy; quota CPU | — | `apply` warstwy `cluster` < 15 min, `destroy` sprząta wszystko; CI wypycha obraz bez kluczy |
| 1 | Pierwsze wdrożenie | chart Helm usług, Deployment/Service/ConfigMap/Secret, Gateway API, minimalne Strimzi (1 broker), CNPG, Redis, Job seeda | `rolling-deploy` → 5xx (brak probe'ów, brak `preStop`) | 0 błędów 5xx podczas `helm upgrade` przy ruchu bazowym; jedna komenda stawia i sprząta całość |
| 2 | Obserwowalność | kube-prometheus-stack, Tempo, dashboardy (RED per usługa, JVM, lag Kafki, Postgres) | `baseline` przy rosnącym ruchu | trace jednego zakupu przez gateway → usługi → Kafka → konsumentów; wskazane wąskie gardło z dowodem z metryk |
| 3 | Zasoby i JVM | requests/limits, klasy QoS, heap vs limit kontenera | `soak` → OOMKilled, throttling CPU, skoki opóźnień | 30 min `soak` bez OOMKilled; uzasadnione wartości requests/limits |
| 4 | Skalowanie podów | HPA na CPU, potem na metryce zapytań, `behavior`, startup probe, KEDA cron (skalowanie przed startem sprzedaży) | `flash-sale` → HPA nie nadąża, flapping replik (pula `apps` o stałym rozmiarze) | `flash-sale`: 5xx < 1 %, brak flappingu |
| 5 | Skalowanie maszyn | Cluster Autoscaler, zapasowe pody niskiego priorytetu, PDB, PriorityClass, topology spread, obsługa Spot | `flash-sale` przy `apps` min 1 → pody Pending przez minuty; `spot-preemption` | od startu peaku do gotowości podów < 2 min; utrata węzła Spot w trakcie sprzedaży: 5xx < 1 % |
| 6 | Baza danych | pule połączeń, PgBouncer (CNPG Pooler), strategia blokowania, cache dostępności, ShedLock | `flash-sale` przy 40 replikach rezerwacji → `too many connections`, burze ponowień, cache stampede | brak błędów połączeń; p95 rezerwacji < 300 ms; audyt OK |
| 7 | Kafka pod obciążeniem | 3 brokery na 3 węzłach `data`, RF=3, `min.insync.replicas=2`, partycje, klucz, KEDA (lag), rebalancing kooperatywny, DLQ | lag `ticket-service` i capture rośnie; konsumentów więcej niż partycji; gorąca partycja; `broker-failure` przy jednym brokerze (RF=1) zatrzymuje cały przepływ, a przy storage `ephemeral` gubi zdarzenia; audyt pokazuje bilety zgubione przez pominięte wiadomości | lag wraca < 1 000 w 3 min po peaku; zabicie brokera w trakcie sprzedaży: przetwarzanie wznawia się < 1 min, zero zgubionych zamówień i biletów |
| 8 | Ochrona przed przeciążeniem | limit zapytań, poczekalnia, timeouty, circuit breaker, bulkhead | `bot-attack`; `slow-payments` → wątki `reservation-service` czekają na autoryzację bez timeoutu, stają też zwykłe rezerwacje (wspólna pula wątków), gateway zwraca timeouty | przy `bot-attack` p95 zwykłych klientów ±20 % względem bazy; przy `slow-payments` katalog i rezerwacje bez 5xx, checkout szybko odpowiada `503`, gdy operator leży; zaległe capture dokańczają się po jego powrocie |
| 9 | Dodatki (opcjonalne) | Argo CD, AOT cache / GraalVM native vs JVM, Chaos Mesh, opcjonalnie Schema Registry | porównanie zimnego startu | zmierzony czas startu i jego wpływ na `flash-sale` |

### 5.10 Koszty (orientacyjnie)

- Warstwa `foundation`: ~0 $/mies. (grosze za storage obrazów i stanu).
- Sesja: ~0,6–1 $/h (pule `system` i `data` on-demand, `apps` i `loadgen` na Spot, NAT, LB; opłata za zarządzanie
  klastrem pokryta darmowym limitem GKE dla jednego klastra strefowego). Sesja 4 h ≈ 2,5–4 $; etapy 5 i 7 drożej.
- Alert budżetowy: domyślnie 50 $/mies., progi 50/90/100 % — wartość do zmiany przez właściciela **(Claude)**.
- Każdy opis etapu kończy się sekcją sprzątania; do tego nocny bezpiecznik (§5.7).

### 5.11 Struktura repo

```
flash-sale-k8s/
├── services/                 # Claude: usługi Spring
│   ├── gateway/
│   ├── catalog-service/
│   ├── reservation-service/
│   ├── payment-service/
│   ├── ticket-service/
│   └── payment-provider-mock/
├── libs/common-events/       # Claude: wspólne zdarzenia
├── load-tests/               # Claude: scenariusze k6, skrypt audytu
├── scripts/                  # Claude: tag obrazu, kontrola i sprzątanie płatnych zasobów
├── infra/                    # właściciel
│   ├── terraform/foundation/
│   ├── terraform/cluster/
│   └── k8s/                  # charty Helm, values, manifesty
├── .github/workflows/        # Claude: CI, bezpiecznik
└── docs/
    ├── stages/               # Claude: opisy etapów
    └── superpowers/specs/    # ten dokument
```

## 6. Kolejność prac Claude'a

1. Opis etapu 0, workflow CI (czeka na zmienne z warstwy `foundation`) i bezpiecznik.
2. Wszystkie usługi z pełnym przepływem, testami i Dockerfile'ami; scenariusze `baseline` i `rolling-deploy`;
   opis etapu 1 — gotowe, zanim właściciel skończy etap 0.
3. Dalej zawsze jeden etap do przodu: opis etapu, jego scenariusze, ewentualne przełączniki.
4. W trakcie etapów: pomoc w rozmowie, przegląd kodu infrastruktury na prośbę, rozwiązania tylko na prośbę.

## 7. Zostawione wykonawcy

- Dokładne wersje (Spring Boot, Spring Cloud, Strimzi, CNPG, KEDA, charty) — sprawdzone na starcie.
- Model danych i schematy tabel, szczegóły API (DTO, kody błędów) w ramach zarysu z §5.2.
- Implementacja poczekalni, wybór biblioteki PDF.
- Dokładne wartości ruchu i progów — kalibrowane po pierwszych pomiarach.
- Sposób dostarczenia metryk do HPA w etapie 4 (Prometheus Adapter albo KEDA) — rozstrzyga opis etapu.
