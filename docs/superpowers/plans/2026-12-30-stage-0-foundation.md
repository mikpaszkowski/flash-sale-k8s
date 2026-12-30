# Etap 0 (Fundament) — plan implementacji

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Dostarczyć wszystko, czego właściciel potrzebuje do etapu 0: pierwszą działającą usługę, CI wypychające jej obraz bez kluczy, bezpiecznik kosztów i opis etapu.

**Architecture:** Maven multi-module z jedną prawdziwą usługą (`payment-provider-mock`), bo nie ma zależności i pozwala sprawdzić całą ścieżkę kod → obraz → rejestr. Logika CI i bezpiecznika siedzi w skryptach bash testowanych na atrapach `gcloud`/`kubectl`; workflow tylko je wywołują. Infrastrukturę pisze właściciel — ten plan jej nie zawiera.

**Tech Stack:** Java 25, Spring Boot 4.2.1 (Web MVC, Actuator, Validation), Maven Wrapper, Docker, GitHub Actions, bash, gcloud, kubectl.

**Spec:** `docs/superpowers/specs/2026-12-29-flash-sale-k8s-design.md` (§5.2, §5.5, §5.7, §5.9 etap 0, §5.11)

**Następny plan:** etap 1 — `libs/common-events`, pozostałe pięć usług, tracing we wszystkich usługach (także w mocku), test E2E w Docker Compose, scenariusze `baseline` i `rolling-deploy`, opis etapu 1.

## Global Constraints

- Java 25, Spring Boot 4.2.1. Spring Cloud 2026.0.1 dochodzi dopiero w następnym planie, razem z pierwszą usługą, która go używa.
- groupId `io.github.mikpaszkowski.flashsale`, wersja `0.1.0-SNAPSHOT`; pakiet mocka `io.github.mikpaszkowski.flashsale.paymentmock`.
- Każda usługa słucha na porcie 8080, Actuator na tym samym porcie.
- Repo jest publiczne: żadnych sekretów, identyfikatora projektu GCP ani prywatnych adresów e-mail w plikach i commitach.
- Repo nie zawiera Terraforma, manifestów k8s ani gotowych rozwiązań etapów. Opis etapu prowadzi pytaniami.
- Kwoty w groszach (`long`). Teksty dla właściciela po polsku; nazwy w kodzie po angielsku.
- Akcje GitHub przypięte pełnym SHA:
  - `actions/checkout@3d3c42e5aac5ba805825da76410c181273ba90b1 # v7.0.1`
  - `actions/setup-java@d1374f8ac74474200d16ef8ecee22c7ae7a51880 # v6.3.0`
  - `docker/setup-buildx-action@f87e5991a6d7451dcb8d9637bfbc97413f497069 # v4.4.1`
  - `docker/build-push-action@c3c9e263c25d99ce0380d002d59b67737d91b0dc # v7.4.0`
  - `docker/login-action@8aa5831fb8d48d8f76594c7ddde61ae58019f550 # v4.8.0`
  - `google-github-actions/auth@9f7340860df7cdfaba9f643d21e26ff0024a5e77 # v3.1.0`
  - `google-github-actions/setup-gcloud@aa5489c8933f4cc7a4f7d45035b3b1440c9c10db # v3.0.1`
- Kontrakt z infrastrukturą właściciela: region `europe-west1`, strefa `europe-west1-b`, klaster `flash-sale`, repozytorium Artifact Registry `flash-sale`; zmienne repo GitHub `GCP_PROJECT_ID`, `GCP_WIF_PROVIDER`, `GCP_CI_SERVICE_ACCOUNT`, `GCP_COST_GUARD_SERVICE_ACCOUNT`.

## Review Focus

1. `gcloud` zwraca błąd (wygasłe logowanie, brak uprawnień) → `cost-guard.sh` kończy się kodem 2 i nigdy nie ogłasza, że nic nie zostało (zadanie 4).
2. API klastra nie odpowiada → bezpiecznik i tak usuwa klaster (zadanie 4).
3. Literówka w polu `POST /admin/behavior` → `400`, a nie ciche zignorowanie, po którym scenariusz niczego nie psuje (zadanie 2).
4. Przerwa operatora (`outage`) → readiness poda mocka zostaje `200`; inaczej k8s wyjmie go z Service i klient zobaczy inny błąd niż zamierzony (zadanie 2).
5. Brak albo pusty `Idempotency-Key` → `400`, a nie wspólny identyfikator dla wszystkich płatności (zadanie 1).

---

### Task 1: Szkielet Mavena i `payment-provider-mock`: autoryzacja i obciążenie

**Files:**
- Create: `pom.xml`, `mvnw`, `mvnw.cmd`, `.mvn/wrapper/maven-wrapper.properties`
- Create: `services/payment-provider-mock/pom.xml`, `services/payment-provider-mock/src/main/resources/application.yaml`
- Create: `services/payment-provider-mock/src/main/java/io/github/mikpaszkowski/flashsale/paymentmock/` — `PaymentProviderMockApplication.java`, `PaymentController.java`, `PaymentApi.java` (rekordy żądań i odpowiedzi), `ProviderIds.java`
- Test: `services/payment-provider-mock/src/test/java/io/github/mikpaszkowski/flashsale/paymentmock/PaymentControllerTest.java`

**Interfaces:**
- Produces (HTTP, używa `payment-service` w następnym planie):
  - `POST /authorize`, nagłówek `Idempotency-Key`, body `{"amount":12000,"currency":"PLN","cardToken":"tok_ok"}` → `200 {"authorizationId":"auth_<uuid>","status":"APPROVED"}`; `cardToken = "tok_declined"` → `200 {"status":"DECLINED"}` bez `authorizationId`.
  - `POST /capture`, nagłówek `Idempotency-Key`, body `{"authorizationId":"auth_…","amount":12000}` → `200 {"captureId":"cap_<uuid>","status":"CAPTURED"}`.
- Produces (Java): `ProviderIds.of(String prefix, String idempotencyKey): String` — `prefix + UUID.nameUUIDFromBytes(...)`. Identyfikator wynika z klucza, więc idempotencja nie wymaga pamięci i przeżywa restart poda (pula `apps` jest na Spot).

- [ ] **Step 1:** Zainstaluj JDK 25 (`brew install openjdk@25`, keg-only — nie zmienia domyślnej Javy). Utwórz oba `pom.xml` (parent `spring-boot-starter-parent:4.2.1`, `java.version=25`; startery `webmvc`, `validation`, `actuator`, `micrometer-registry-prometheus`; testowo `webmvc-test`; `finalName` = `app`), klasę startową i Maven Wrapper dla Mavena 3.9.10 (`mvn wrapper:wrapper -Dmaven=3.9.10`).
- [ ] **Step 2:** `application.yaml`: `spring.threads.virtual.enabled: true` (wolny operator nie może ograniczać się własną pulą wątków), `management.endpoints.web.exposure.include: health,info,prometheus`, `management.endpoint.health.probes.enabled: true`, `spring.jackson.deserialization.fail-on-unknown-properties: true`.
- [ ] **Step 3:** Napisz testy (MockMvc, pełny kontekst):
  - `approvesAuthorization` — `200`, `status=APPROVED`, `authorizationId` zaczyna się od `auth_`.
  - `sameIdempotencyKeyReturnsSameAuthorization` — dwa wywołania z kluczem `k1` dają ten sam `authorizationId`; klucz `k2` daje inny.
  - `declinesDeclinedToken` — `tok_declined` → `200`, `status=DECLINED`, pola `authorizationId` nie ma.
  - `capturesIdempotently` — dwa wywołania z tym samym kluczem dają ten sam `captureId` z prefiksem `cap_`.
  - `rejectsMissingOrBlankIdempotencyKey` — brak nagłówka oraz `"  "` → `400`, dla obu endpointów.
  - `rejectsNonPositiveAmount` — `amount` równe `0` i `-1` → `400`, dla obu endpointów.
- [ ] **Step 4:** `JAVA_HOME=$(brew --prefix openjdk@25) ./mvnw -B -ntp verify` → testy nie przechodzą (404).
- [ ] **Step 5:** Zaimplementuj `PaymentController`, `PaymentApi`, `ProviderIds`.
- [ ] **Step 6:** Ta sama komenda → `BUILD SUCCESS`.
- [ ] **Step 7:** Commit `Add Maven skeleton and payment provider mock`.

---

### Task 2: Pokrętła mocka: opóźnienie, błędy, przerwa

**Files:**
- Create w pakiecie mocka: `behavior/EndpointBehavior.java`, `behavior/Behavior.java`, `behavior/BehaviorPatch.java`, `behavior/BehaviorStore.java`, `behavior/LatencySampler.java`, `behavior/FaultInjector.java`, `AdminController.java`
- Modify: `PaymentController.java` (wywołuje `FaultInjector` przed obsługą), `application.yaml` (wartości startowe)
- Test: `behavior/LatencySamplerTest.java`, `AdminControllerTest.java`

**Interfaces:**
- Consumes: endpointy z zadania 1.
- Produces (HTTP, używają scenariusze k6):
  - `GET /admin/behavior` → `{"authorize":{"latencyP50Ms":80,"latencyP99Ms":300,"errorRate":0.0,"outage":false},"capture":{"latencyP50Ms":120,"latencyP99Ms":500,"errorRate":0.0,"outage":false}}` (to są też wartości startowe, `mock.behavior.*`).
  - `POST /admin/behavior` — częściowa zmiana: pominięty endpoint albo pole zachowuje wartość; odpowiedź `200` z pełnym stanem.
- Produces (Java): `EndpointBehavior(long latencyP50Ms, long latencyP99Ms, double errorRate, boolean outage)`; `BehaviorStore.current(): Behavior`, `BehaviorStore.apply(BehaviorPatch): Behavior`; `LatencySampler.sampleMs(long p50, long p99): long`; `FaultInjector.apply(EndpointBehavior): void`.

Reguły: `0 ≤ p50 ≤ p99 ≤ 120000`; `p50 = 0` tylko razem z `p99 = 0`; `0 ≤ errorRate ≤ 1`; naruszenie → `400`, stan bez zmian. Kolejność: `outage` → natychmiastowe `503`; potem opóźnienie; potem błąd `500` z prawdopodobieństwem `errorRate`. Rozkład opóźnienia jest log-normalny: `p50 * exp(σ·z)`, `σ = ln(p99/p50) / 2.3263`, `z` z rozkładu normalnego, wynik obcięty do 120000.

- [ ] **Step 1:** `LatencySamplerTest` (ziarno `42`, 100 000 próbek): `matchesConfiguredPercentiles` — dla p50=100, p99=1000 empiryczne p50 mieści się w 95–105, p99 w 930–1070; `zeroMeansNoLatency` — `sampleMs(0,0) == 0`; `constantWhenPercentilesAreEqual` — `sampleMs(50,50) == 50`.
- [ ] **Step 2:** `AdminControllerTest` (stan przywracany po każdym teście):
  - `returnsDefaults` — dokładnie JSON z bloku Interfaces.
  - `patchKeepsOmittedValues` — `{"authorize":{"errorRate":0.5}}` zmienia tylko to pole.
  - `outageAffectsOnlyChosenEndpoint` — `authorize.outage=true` → `/authorize` `503`, `/capture` `200`.
  - `outageKeepsReadinessUp` — przy przerwie obu endpointów `/actuator/health/readiness` → `200`.
  - `errorRateOneAlwaysFails` — `/capture` → `500`.
  - `retryAfterErrorReturnsStableId` — po `errorRate=1`, a potem `0`, ten sam klucz daje ten sam `authorizationId` co świeże wywołanie.
  - `rejectsInvalidValues` — p50 > p99, `errorRate=1.5`, `errorRate=-0.1`, p99=120001, p50=0 z p99=100 → `400`, a `GET` zwraca stan bez zmian.
  - `rejectsUnknownField` — `{"authorize":{"latencyP50":10}}` → `400`.
- [ ] **Step 3:** Uruchom `./mvnw -B -ntp verify` → testy nie przechodzą.
- [ ] **Step 4:** Zaimplementuj klasy; `BehaviorStore` trzyma stan w `AtomicReference` i podmienia go w całości.
- [ ] **Step 5:** `./mvnw -B -ntp verify` → `BUILD SUCCESS`.
- [ ] **Step 6:** Commit `Add controllable faults to payment provider mock`.

---

### Task 3: Obraz, tag i CI

**Files:**
- Create: `services/payment-provider-mock/Dockerfile`, `.dockerignore`, `scripts/image-tag.sh`, `scripts/tests/image-tag.test.sh`, `.github/workflows/ci.yml`
- Modify: `.gitignore` (dodaj `gha-creds-*.json`)

**Interfaces:**
- Produces: `scripts/image-tag.sh <usługa>` → na stdout pełny SHA ostatniego commita, który zmienił `services/<usługa>`, `libs`, `pom.xml`, `.mvn`, `mvnw` lub `.dockerignore`; nieznana usługa albo brak argumentu → kod 2.
- Produces: obraz `europe-west1-docker.pkg.dev/$GCP_PROJECT_ID/flash-sale/<usługa>:<tag>`, `linux/amd64`.

- [ ] **Step 1:** `image-tag.test.sh` tworzy tymczasowe repo git i sprawdza: zmiana w usłudze A zmienia tag A, a nie B; zmiana w `pom.xml` zmienia oba; zmiana w `docs/` nie zmienia żadnego; nieznana usługa → kod 2.
- [ ] **Step 2:** `bash scripts/tests/image-tag.test.sh` → FAIL; napisz `image-tag.sh`; ponownie → PASS.
- [ ] **Step 3:** Dockerfile (kontekst = katalog główny repo): etap `build` na `eclipse-temurin:25-jdk-noble`, `./mvnw -B -ntp -pl services/payment-provider-mock -am package -DskipTests`, rozpakowanie przez `java -Djarmode=tools -jar app.jar extract`; etap końcowy na `eclipse-temurin:25-jre-noble`, `USER 10001:10001` (numerycznie, żeby działało `runAsNonRoot`), `ENTRYPOINT ["java","-jar","app.jar"]`. Bez flag JVM: domyślne ustawienia są przełącznikiem etapu 3, a flagi podaje się przez `JAVA_TOOL_OPTIONS`.
- [ ] **Step 4:** `.dockerignore`: `.git`, `**/target`, `docs`, `infra`, `load-tests`, `.idea`, `gha-creds-*.json`.
- [ ] **Step 5:** Zbuduj obraz lokalnie i uruchom: `/actuator/health/readiness` → `200`, `POST /authorize` → `APPROVED`, `id -u` w kontenerze → `10001`; potem usuń kontener.
- [ ] **Step 6:** `ci.yml` — wyzwalacze `pull_request`, `push` do `main`, `workflow_dispatch`; domyślnie `permissions: contents: read`; `concurrency` anuluje poprzednie przebiegi tylko dla PR:
  - `test`: `./mvnw -B -ntp verify`, testy skryptów, `shellcheck` skryptów, `actionlint` (`rhysd/actionlint:1.7.12`).
  - `services`: lista katalogów `services/*/Dockerfile` jako JSON dla matrycy.
  - `images` (po `test`, matryca usług, `id-token: write`, checkout z `fetch-depth: 0`): zawsze buduje obraz. Wypycha tylko na `main`, gdy `vars.GCP_PROJECT_ID` jest ustawione i `docker buildx imagetools inspect` nie znajduje tagu. Logowanie: `auth` z `token_format: access_token`, potem `docker/login-action` z użytkownikiem `oauth2accesstoken`.
- [ ] **Step 7:** `actionlint` i `shellcheck` bez uwag. Commit `Add image build and CI workflow`.

---

### Task 4: Bezpiecznik kosztów

**Files:**
- Create: `scripts/cost-guard.sh`, `scripts/tests/cost-guard.test.sh`, `.github/workflows/cost-guard.yml`

**Interfaces:**
- Produces: `GCP_PROJECT_ID=… scripts/cost-guard.sh check|clean`; opcjonalnie `CLUSTER_NAME` (domyślnie `flash-sale`), `CLUSTER_ZONE` (domyślnie `europe-west1-b`). Kody: `0` nic płatnego nie zostało, `1` coś zostało (lista na stdout), `2` błąd użycia albo `gcloud`.

`check` wypisuje klastry, maszyny, dyski, forwarding rules i zarezerwowane adresy IP w całym projekcie. `clean`: (1) jeśli klaster istnieje, pobiera poświadczenia przez `--dns-endpoint` do tymczasowego `KUBECONFIG` i usuwa wszystkie obiekty `gateways.gateway.networking.k8s.io` z limitem 300 s; niepowodzenie daje ostrzeżenie; (2) usuwa klaster; (3) usuwa dyski `pvc-*` bez użytkowników w strefie klastra; (4) uruchamia `check` i zwraca jego kod.

- [ ] **Step 1:** `cost-guard.test.sh` podstawia na `PATH` atrapy `gcloud` i `kubectl`, które zapisują wywołania i zwracają zadane wyniki. Przypadki:
  - `check` przy pustym projekcie → 0; przy samym dysku → 1 i nazwa dysku na stdout.
  - `check`, gdy `gcloud` zwraca błąd → 2, bez komunikatu o czystym projekcie.
  - `clean` z klastrem → kolejność wywołań: usunięcie Gateway, usunięcie klastra, usunięcie dysków.
  - `clean`, gdy `kubectl` zawodzi → klaster i tak usunięty.
  - `clean` bez klastra → brak wywołań `kubectl`, dyski sprzątnięte.
  - `clean`, gdy usunięcie klastra zawodzi → kod różny od 0, klaster na liście.
  - lista dysków do usunięcia używa filtra `name~^pvc-` i `-users:*`.
  - brak `GCP_PROJECT_ID` albo zła komenda → 2, zero wywołań `gcloud`.
- [ ] **Step 2:** Uruchom → FAIL; napisz `cost-guard.sh`; uruchom → PASS; `shellcheck` bez uwag.
- [ ] **Step 3:** `cost-guard.yml`: `schedule` z `cron: '7 1 * * *'` i `timezone: "Europe/Warsaw"` (nie o pełnej godzinie, bo wtedy GitHub najczęściej opóźnia przebiegi) oraz `workflow_dispatch`; działa tylko, gdy `vars.GCP_COST_GUARD_SERVICE_ACCOUNT` jest ustawione; `setup-gcloud` z `install_components: gke-gcloud-auth-plugin`; `timeout-minutes: 45`; wywołuje `scripts/cost-guard.sh clean`.
- [ ] **Step 4:** `actionlint` bez uwag. Commit `Add nightly cost guard`.

---

### Task 5: Opis etapu 0

**Files:**
- Create: `docs/stages/00-fundament.md`
- Modify: `README.md` (status, link do etapu 0, jak zbudować i przetestować)

**Interfaces:**
- Consumes: kontrakt z Global Constraints, `scripts/cost-guard.sh`, `scripts/image-tag.sh`, workflow `ci.yml` i `cost-guard.yml`.

- [ ] **Step 1:** Napisz opis w układzie z §5.9: cel; zanim zaczniesz (płatne konto, dedykowany projekt, wersje narzędzi — lokalne Terraform 1.5.7 i kubectl 1.30 są za stare — oraz sprawdzenie quota); co budujesz w obu warstwach; kontrakt nazw i zmiennych; uprawnienia potrzebne obu kontom usług; czego szukać; pytania naprowadzające; kryterium zaliczenia z komendami; sprzątanie i koszty. Bez gotowego Terraforma.
- [ ] **Step 2:** Sprawdź: każda nazwa w opisie zgadza się ze skryptami i workflow; każda komenda `scripts/…` z opisu istnieje i działa; linki względne prowadzą do istniejących plików.
- [ ] **Step 3:** Zaktualizuj README. Commit `Add stage 0 guide`.
