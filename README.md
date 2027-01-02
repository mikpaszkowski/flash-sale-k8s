# flash-sale-k8s

System sprzedaży biletów typu „flash sale” na Google Kubernetes Engine, zbudowany do nauki
skalowania, obsługi nagłych peaków ruchu, Kafki oraz Spring Boot / Spring Cloud na Kubernetesie.

- **Aplikacja:** usługi w Spring Boot + Spring Cloud (Gateway, Stream, Circuit Breaker, Kubernetes)
- **Infrastruktura:** GKE Standard, Terraform, Helm, Strimzi (Kafka), CloudNativePG (Postgres), Redis
- **Ruch:** scenariusze k6 (start sprzedaży, atak botów, wolne płatności)

Nauka przebiega etapami: prosta konfiguracja → test obciążenia ją psuje → diagnoza i poprawka.

> Status: etap 0 gotowy do budowy. Gotowe usługi: `payment-provider-mock`, `reservation-service`.

## Etapy

| # | Etap | Opis |
|---|---|---|
| 0 | Fundament: Terraform, GKE, CI bez kluczy, kontrola kosztów | [00-fundament.md](docs/stages/00-fundament.md) |

Opis następnego etapu powstaje, zanim skończy się poprzedni. Cały plan etapów 0–9 jest
w [dokumencie projektu](docs/superpowers/specs/2026-12-29-flash-sale-k8s-design.md).

## Jak działa system

### 1. Usługi i dane

Sześć usług Spring Boot. Zapytania klientów wchodzą przez `gateway`, usługi rozmawiają ze sobą
przez Kafkę, a jedyne wywołanie synchroniczne między usługami to autoryzacja płatności przy checkoucie.

![Usługi i dane](docs/diagrams/01-uslugi.drawio.png)

### 2. Przepływ zakupu biletu

Checkout czeka na autoryzację karty. Pobranie pieniędzy, wystawienie biletu i mail dzieją się
już asynchronicznie przez Kafkę.

![Przepływ zakupu biletu](docs/diagrams/02-przeplyw-zakupu.drawio.png)

### 3. Infrastruktura w Google Cloud

Warstwa stała istnieje zawsze i prawie nic nie kosztuje. Klaster GKE stawiany jest tylko na czas
sesji ćwiczeń i usuwany po niej. Każda pula węzłów ma swoje przeznaczenie.

![Infrastruktura w Google Cloud](docs/diagrams/03-infrastruktura.drawio.png)

### 4. Wdrażanie i kontrola kosztów

CI buduje obrazy i loguje się do GCP bez kluczy. Infrastrukturę stawia się i usuwa Terraformem
z własnego komputera. Nocny bezpiecznik usuwa klaster, jeśli ktoś zapomni.

![Wdrażanie i kontrola kosztów](docs/diagrams/04-wdrazanie.drawio.png)

Schematy to pliki `.drawio.png` z osadzonym diagramem: można je otworzyć i edytować w draw.io.

## Praca z kodem

Potrzebna jest Java 25 i działający Docker, bo testy uruchamiają prawdziwego Postgresa i Kafkę w kontenerach.
Mavena nie trzeba instalować.

```bash
./mvnw verify                                        # budowa i testy
docker build -f services/payment-provider-mock/Dockerfile -t payment-provider-mock .
for t in scripts/tests/*.test.sh; do bash "$t"; done   # testy skryptów
```
