# Image de production de Parcelle (utilisée par Render, voir render.yaml et docs/DEPLOIEMENT.md)
#
#   docker build -t parcelle .
#   docker run -p 8080:8080 -e DB_HOST=... -e DB_USER=... -e DB_PASSWORD=... parcelle

# ---- 1. Compilation ---------------------------------------------------------
FROM maven:3.9-eclipse-temurin-21 AS compilation
WORKDIR /src
# Les dépendances d'abord : cette couche reste en cache tant que pom.xml ne change pas
COPY pom.xml .
RUN mvn -q -B dependency:go-offline
COPY src src
# Les tests demandent Docker (Testcontainers) : ils tournent en développement, pas ici
RUN mvn -q -B package -DskipTests && cp target/parcelle-*.jar /src/parcelle.jar

# ---- 2. Exécution -----------------------------------------------------------
FROM eclipse-temurin:21-jre
RUN useradd --system --no-create-home parcelle
USER parcelle
WORKDIR /app
COPY --from=compilation /src/parcelle.jar parcelle.jar

ENV SPRING_PROFILES_ACTIVE=prod \
    JAVA_TOOL_OPTIONS="-XX:MaxRAMPercentage=75 -XX:+ExitOnOutOfMemoryError"
EXPOSE 8080
CMD ["java", "-jar", "parcelle.jar"]
