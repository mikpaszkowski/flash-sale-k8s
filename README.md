# flash-sale-k8s

System sprzedaży biletów typu „flash sale” na Google Kubernetes Engine, zbudowany do nauki
skalowania, obsługi nagłych peaków ruchu, Kafki oraz Spring Boot / Spring Cloud na Kubernetesie.

- **Aplikacja:** usługi w Spring Boot + Spring Cloud (Gateway, Stream, Circuit Breaker, Kubernetes)
- **Infrastruktura:** GKE Standard, Terraform, Helm, Strimzi (Kafka), CloudNativePG (Postgres), Redis
- **Ruch:** scenariusze k6 (start sprzedaży, atak botów, wolne płatności)

Nauka przebiega etapami: prosta konfiguracja → test obciążenia ją psuje → diagnoza i poprawka.

> Status: projektowanie.
