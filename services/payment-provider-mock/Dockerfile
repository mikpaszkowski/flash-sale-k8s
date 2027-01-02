# Budowanie z katalogu głównego repo:
#   docker build -f services/payment-provider-mock/Dockerfile -t payment-provider-mock .

FROM eclipse-temurin:25-jdk-noble AS build
WORKDIR /src
COPY . .
RUN ./mvnw -B -ntp -pl services/payment-provider-mock -am package -DskipTests
RUN java -Djarmode=tools -jar services/payment-provider-mock/target/app.jar extract --destination /app

FROM eclipse-temurin:25-jre-noble
WORKDIR /app
# Biblioteki zmieniają się rzadko, kod często: osobne warstwy to krótszy push i pull.
COPY --from=build /app/lib ./lib
COPY --from=build /app/app.jar ./
# Numer zamiast nazwy, bo tylko wtedy Kubernetes umie sprawdzić runAsNonRoot.
USER 10001:10001
EXPOSE 8080
# Bez flag JVM. Podaje się je z zewnątrz przez zmienną JAVA_TOOL_OPTIONS.
ENTRYPOINT ["java", "-jar", "app.jar"]
