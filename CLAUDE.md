# EventHub

Plateforme de réservation d'événements en microservices : Java 21, Spring Boot 4.2, Spring Cloud 2026.0, Maven multi-modules.
Modules : `gateway` (8080), `user-service` (8081), `event-service` (8082), `booking-service` (8083), `common-events` (événements Kafka partagés).
Infra locale : `infra/docker-compose.yml` (Kafka KRaft, Keycloak sur 8180, une base PostgreSQL par service). Lancer depuis `infra/` ou avec `docker compose -f infra/docker-compose.yml ...`.

## Façon de travailler
- Communiquer en français ; commentaires du code en français, pédagogiques.
- L'utilisateur dicte chaque étape : faire exactement ce qui est demandé, sans anticiper les étapes suivantes. Demander en cas d'ambiguïté.

## Migrations de base de données : Liquibase uniquement
- Tous les services utilisent **Liquibase** (`spring-boot-starter-liquibase`), **jamais Flyway**.
- Changelogs en **XML** : `src/main/resources/db/changelog/db.changelog-master.xml` inclut (`<include>`) les fichiers de `db/changelog/changes/`, numérotés `001-...xml`, `002-...xml`.
- Ne jamais modifier un changeset déjà exécuté : créer un nouveau fichier et l'ajouter à la fin du master.
- Nommer explicitement les contraintes (`pk_<table>`, `uk_<table>_<colonne>`) : `GlobalExceptionHandler` s'appuie sur ces noms.
- `spring.jpa.hibernate.ddl-auto: validate` : Liquibase crée le schéma, Hibernate vérifie seulement.

## Structure des packages (par service)
`com.eventhub.<service>` contient `config`, `controller`, `domain`, `repository`, `service`, avec `dto` et `mapper` **à l'intérieur** de `service` (`service/dto`, `service/mapper`).
- Entités : pas de setters publics ni de `@Data` ; création par méthode de fabrique (ex. `User.register`), modifications par méthodes métier ; equals/hashCode basés sur l'id, compatibles avec les proxies Hibernate.
- DTO : records Java avec Bean Validation ; mapping avec MapStruct (`componentModel = "spring"`, `unmappedTargetPolicy = ERROR`).
- Erreurs HTTP au format ProblemDetail (`spring.mvc.problemdetails.enabled: true`).

## Identité utilisateur
Keycloak (realm `eventhub`) détient les comptes. Dans user-service, `User.id` est un UUID interne ; l'identifiant partagé entre services est `keycloakId` (le `sub` du JWT).

## Tests
`./mvnw -pl <service> -am test` : tests unitaires purs, slices (`@WebMvcTest`, `@DataJpaTest`) et Testcontainers (Docker requis).
Spring Boot 4 : packages de test déplacés (ex. `org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest`, `org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest`).
