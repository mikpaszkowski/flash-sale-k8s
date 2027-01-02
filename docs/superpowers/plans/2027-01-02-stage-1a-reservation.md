# Etap 1a (wspólne zdarzenia i `reservation-service`) — plan implementacji

> **For agentic workers:** REQUIRED SUB-SKILL: Use superpowers:subagent-driven-development (recommended) or superpowers:executing-plans to implement this plan task-by-task. Steps use checkbox (`- [ ]`) syntax for tracking.

**Goal:** Usługa, która rezerwuje miejsca, przyjmuje checkout i prowadzi zamówienie do końca na podstawie zdarzeń z Kafki, bez sprzedania jednego miejsca dwa razy.

**Architecture:** Spring MVC + `JdbcClient` z jawnym SQL (zamiast JPA), bo blokady wierszy są tematem etapu 6 i mają być widoczne w kodzie. Zmiana stanu i zdarzenie trafiają do bazy w jednej transakcji (outbox), a osobne zadanie wysyła je do Kafki przez Spring Cloud Stream. Wywołanie płatności odbywa się poza transakcją.

**Tech Stack:** Java 25, Spring Boot 4.2.1, Spring Cloud 2026.0.1 (Stream 5.1.1, binder Kafka), PostgreSQL 18, Flyway, Testcontainers 2.0.5.

**Spec:** `docs/superpowers/specs/2026-12-29-flash-sale-k8s-design.md` (§5.1–5.5, §5.8)

**Podział etapu 1 (każda część to osobny plan i PR):** 1a — ten plan; 1b — `payment-service`, `ticket-service`; 1c — `catalog-service`, `gateway`; 1d — tracing we wszystkich usługach, test E2E w Docker Compose, scenariusze `baseline` i `rolling-deploy`, opis etapu 1.

## Global Constraints

- Wszystkie ograniczenia z planu etapu 0 obowiązują dalej (wersje, pakiety, port 8080, brak danych prywatnych, brak manifestów k8s).
- Pakiety: `io.github.mikpaszkowski.flashsale.events` (biblioteka), `io.github.mikpaszkowski.flashsale.reservation` (usługa).
- Obrazy w testach: `postgres:18.7-alpine`, `apache/kafka:4.3.2`.
- `reservation-service` nie używa wątków wirtualnych: wspólna pula wątków Tomcata jest tematem etapu 8.
- Domyślne ustawienia są naiwne (§5.4): `optimistic` z ponowieniami bez przerw, Hikari 10, brak timeoutu do płatności, zadania cykliczne w każdej replice. Pozostałe przełączniki (ShedLock, klucz partycji, circuit breaker, bulkhead) dochodzą z etapem, który ich używa.
- Twarde niezmienniki obowiązują przy każdym ustawieniu: miejsce nigdy nie należy do dwóch aktywnych zamówień; autoryzowane zamówienie nie traci miejsc przez wygaśnięcie.

## Review Focus

1. Rezerwacja wygasa, gdy trwa autoryzacja płatności → klient dostaje `409`, zamówienie nie powstaje, miejsca nie mają dwóch właścicieli (zadanie 3).
2. Klient ponawia udany checkout albo wysyła dwa naraz → to samo `orderId`, jedno zamówienie (zadanie 3).
3. `tickets.issued` dociera przed `payments.completed`, bo to różne topiki → zamówienie kończy jako `TICKET_ISSUED`, nie cofa się do `PAID` (zadanie 4).
4. To samo zdarzenie przychodzi drugi raz → bez skutku (zadanie 4).
5. Kafka nie działa → rezerwacja i checkout dalej działają, zdarzenia czekają w outboxie i wychodzą po jej powrocie (zadanie 4).

---

### Task 1: `libs/common-events`

**Files:**
- Create: `libs/common-events/pom.xml`, `libs/common-events/src/main/java/io/github/mikpaszkowski/flashsale/events/` — `Topics`, `SeatStatus`, `InventoryChanged`, `OrderAuthorized`, `PaymentCompleted`, `PaymentFailed`, `TicketIssued`, `SeedEvents`
- Modify: `pom.xml` (moduł, `spring-cloud-dependencies:2026.0.1` w `dependencyManagement`)
- Test: `SeedEventsTest`, `EventsJsonTest`

**Interfaces (Produces):**
- `Topics`: `ORDERS_AUTHORIZED = "orders.authorized"`, `PAYMENTS_COMPLETED`, `PAYMENTS_FAILED`, `TICKETS_ISSUED`, `INVENTORY_CHANGED` (nazwy z §5.3).
- Każde zdarzenie zaczyna się od `UUID messageId, Instant occurredAt`. Dalej:
  - `InventoryChanged(…, long eventId, List<SeatChange> seats)`, `SeatChange(long seatId, String sectionId, SeatStatus status, long version)`; `SeatStatus { AVAILABLE, HELD, SOLD }`. `version` rośnie przy każdej zmianie miejsca, więc odbiorca może odrzucić zmianę starszą niż ta, którą zna.
  - `OrderAuthorized(…, UUID orderId, long eventId, String clientId, List<Long> seatIds, long amount, String currency, String authorizationId)`
  - `PaymentCompleted(…, UUID orderId, long eventId, String clientId, List<Long> seatIds, long amount, String currency, String captureId)`
  - `PaymentFailed(…, UUID orderId, long eventId, String reason)`
  - `TicketIssued(…, UUID orderId, long eventId, List<Long> seatIds)`
- `SeedEvents.ALL: List<SeedEvent>`, `SeedEvent(long id, String name, int sections, int seatsPerSection, long price)`; `seatId(section, number) = id * 1_000_000 + (section - 1) * seatsPerSection + number`, `sectionId(n) = "S01"…`. Wydarzenie 1 jest gorące: 50 sektorów po 1000 miejsc. Wydarzenia 2–5: 10 sektorów po 200 miejsc.

- [x] Test → FAIL → implementacja → PASS → commit `Add shared Kafka events`.

---

### Task 2: Rezerwacja miejsc

**Files:**
- Create: `services/reservation-service/` — `pom.xml`, `application.yaml`, `db/migration/V1__reservation.sql`, `ReservationServiceApplication`, pakiety `seats` (`SeatStore`, `LockingStrategy`), `reservations` (`ReservationController`, `ReservationService`, `ReservationStore`), `seed` (`SeedRunner`), `outbox` (`Outbox`)
- Test: `ReservationApiTest`, `SeatContentionTest`, `SeedRunnerTest`, `IntegrationTest` (wspólna baza testów z kontenerami)

**Interfaces:**
- Consumes: `SeedEvents`, `InventoryChanged`, `Topics` z zadania 1.
- Produces (HTTP): `POST /api/reservations`, nagłówek `X-Client-Id`, body `{"eventId":1,"seatIds":[…]}` albo `{"eventId":1,"sectionId":"S01","quantity":2}` → `201 {id, eventId, status, seats:[{id, sectionId, number, price}], totalAmount, expiresAt}`; `409` gdy miejsca zajęte; `404` gdy wydarzenie, sektor albo miejsce nie istnieje; `400` przy złym żądaniu (oba warianty naraz, żaden, 0 albo ponad 10 miejsc, powtórzone miejsce, brak `X-Client-Id`). `GET /api/reservations/{id}` → to samo body albo `404`.
- Produces (Java): `Outbox.add(String topic, long partitionKey, UUID messageId, Object event)`; działa tylko w otwartej transakcji.

Schemat: `seat(id, event_id, section_id, number, price, status, reservation_id, version)`, `reservation(id, event_id, client_id, status, seat_ids, total_amount, expires_at, created_at)`, `orders(id, reservation_id UNIQUE, event_id, client_id, status, amount, currency, authorization_id, created_at, updated_at)`, `order_seat(order_id, seat_id, active)` z częściowym indeksem unikalnym na `seat_id WHERE active` (ostatnia linia obrony), `outbox(id, message_id, topic, partition_key, payload, created_at, published_at)`, `processed_message(message_id)`.

Strategie (`reservation.locking.strategy`), każda próba w osobnej transakcji:
- `optimistic`: odczyt bez blokady, `UPDATE … WHERE id = ? AND version = ?`; konflikt → ponowienie od razu, najwyżej `reservation.locking.max-attempts` (10) prób, potem `409`.
- `pessimistic`: `SELECT … ORDER BY id FOR UPDATE`.
- `skip-locked`: `SELECT … ORDER BY id FOR UPDATE SKIP LOCKED`.

- [x] Testy API (wszystkie odpowiedzi z bloku Interfaces; zapis `inventory.changed` w outboxie razem z rezerwacją).
- [x] `SeatContentionTest` dla każdej strategii: 50 wątków po 2 miejsca w sektorze z 40 miejscami → żadne miejsce nie ma dwóch rezerwacji, suma miejsc w udanych rezerwacjach równa się liczbie miejsc `HELD`; 20 wątków o to samo miejsce → dokładnie jedno `201`.
- [x] `SeedRunnerTest`: dwukrotne uruchomienie daje 58 000 miejsc.
- [x] FAIL → implementacja → PASS → commit `Add seat reservation with selectable locking`.

---

### Task 3: Checkout i zamówienia

**Files:**
- Create: pakiet `orders` — `CheckoutService`, `OrderStore`, `OrderController`; pakiet `payments` — `PaymentClient`
- Modify: `ReservationController` (endpoint checkout), `application.yaml`
- Test: `CheckoutApiTest`, `PaymentStub` (serwer HTTP w teście)

**Interfaces:**
- Consumes: `Outbox`, `ReservationStore` z zadania 2.
- Consumes (HTTP, dostarczy `payment-service` w 1b): `POST {payment.base-url}/authorizations`, nagłówek `Idempotency-Key` = id rezerwacji, body `{"amount","currency","cardToken"}` → `200 {"authorizationId","status":"APPROVED|DECLINED"}`.
- Produces (HTTP): `POST /api/reservations/{id}/checkout`, body `{"cardToken":"tok_ok"}` → `202 {"orderId"}`; `402` odmowa; `409` rezerwacja wygasła; `503` błąd płatności; `504` timeout; `404`. `GET /api/orders/{id}` → `{id, reservationId, eventId, status, amount, currency, seatIds}`.

Kolejność: (1) krótka transakcja sprawdza rezerwację; (2) autoryzacja poza transakcją; (3) druga transakcja blokuje rezerwację, sprawdza, że nadal jest `HELD`, tworzy zamówienie i `orders.authorized`. Rezerwacja po terminie, ale jeszcze niezwolniona, przechodzi. `payment.read-timeout` domyślnie puste, czyli brak limitu.

- [x] Testy: każda odpowiedź z bloku Interfaces; po `402` i `503` rezerwacja zostaje `HELD` i ponowny checkout się udaje; ponowiony i równoległy checkout → to samo `orderId`; wygaśnięcie w trakcie autoryzacji → `409`, zero zamówień.
- [x] FAIL → implementacja → PASS → commit `Add checkout with synchronous payment authorization`.

---

### Task 4: Outbox → Kafka i wyniki płatności

**Files:**
- Create: `outbox/OutboxPublisher`, `orders/OrderEventsConfiguration` (funkcje `paymentCompleted`, `paymentFailed`, `ticketIssued`), `orders/OrderProgress`
- Modify: `application.yaml` (bindingi, grupa `reservation-service`, producent synchroniczny)
- Test: `OutboxPublisherTest`, `OrderEventsTest`

**Interfaces:**
- Consumes: zdarzenia i topiki z zadania 1, `OrderStore` z zadania 3.
- Produces: wiadomości JSON z kluczem = `eventId` jako tekst; `reservation.outbox.interval` (200 ms), `reservation.outbox.batch-size` (100).

Przejścia: `payments.completed`: `AUTHORIZED → PAID`, miejsca `SOLD`, `inventory.changed`. `payments.failed`: `AUTHORIZED → PAYMENT_FAILED`, miejsca wolne, `order_seat.active = false`, `inventory.changed`; po `PAID` ignorowane. `tickets.issued`: `AUTHORIZED | PAID → TICKET_ISSUED`. Każde zdarzenie zapisuje `messageId` w `processed_message` w tej samej transakcji.

- [x] Testy: wiadomość w Kafce ma właściwy topik, klucz i treść; każde przejście; powtórzone zdarzenie bez skutku; odwrotna kolejność z Review Focus 3; przy niedziałającej Kafce wiersz zostaje niewysłany, a potem wychodzi.
- [x] FAIL → implementacja → PASS → commit `Publish outbox to Kafka and handle payment results`.

---

### Task 5: Wygasanie, audyt i obraz

**Files:**
- Create: `reservations/ExpiryJob`, `audit/AuditController`, `services/reservation-service/Dockerfile`
- Test: `ExpiryJobTest`, `AuditTest`

**Interfaces:**
- Produces: `reservation.hold-duration` (10 min), `reservation.expiry.interval` (5 s), `reservation.expiry.batch-size` (500).
- Produces (HTTP): `GET /admin/audit` → `{"ok", "seatsInManyOrders", "ordersWithoutSeats", "paidWithoutTicket", "authorizedOverFiveMinutes", "unpublishedMessages"}`; `ok` zależy tylko od dwóch pierwszych liczb (wymagane zawsze, §5.8).

- [x] Testy: wygasła rezerwacja → `EXPIRED`, miejsca wolne, `inventory.changed`; rezerwacja po checkoucie nigdy nie wygasa; dwa zadania naraz nie zwalniają niczego dwa razy; audyt wykrywa zamówienie, któremu ręcznie odebrano miejsca.
- [x] FAIL → implementacja → PASS; obraz się buduje i startuje z Postgresem i Kafką; commit `Add reservation expiry, audit and image`.

---

## Ustalenia do opisów etapów

- **Start bez Kafki.** `reservation-service` uruchomiony przy niedostępnej Kafce nie jest gotowy, dopóki ona nie wróci
  (sprawdzone: ponad 4 minuty czekania, gotowość zaraz po powrocie Kafki). To domyślne zachowanie Spring Cloud Stream.
  Skutki: w etapie 1 zły adres Kafki wygląda jak pod, który nigdy nie jest gotowy, a w etapie 7 podczas awarii brokera
  nie da się dołożyć replik. Działająca już replika obsługuje rezerwacje i checkout normalnie.
- **Adres Kafki** podaje się przez `SPRING_KAFKA_BOOTSTRAP_SERVERS`.
- **Seed** to ten sam obraz z `SPRING_PROFILES_ACTIVE=seed`. Potrzebuje tylko bazy i sam kończy pracę.
