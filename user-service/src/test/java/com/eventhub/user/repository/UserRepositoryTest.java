package com.eventhub.user.repository;

import com.eventhub.user.domain.User;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.data.jpa.test.autoconfigure.DataJpaTest;
import org.springframework.boot.jdbc.test.autoconfigure.AutoConfigureTestDatabase;
import org.springframework.boot.testcontainers.service.connection.ServiceConnection;
import org.springframework.dao.DataIntegrityViolationException;
import org.testcontainers.junit.jupiter.Container;
import org.testcontainers.junit.jupiter.Testcontainers;
import org.testcontainers.postgresql.PostgreSQLContainer;
import org.testcontainers.utility.DockerImageName;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * Test "slice" JPA sur un vrai PostgreSQL (Testcontainers) : seuls l'entité, le repository
 * et Liquibase sont chargés (pas de web, pas de Kafka -> démarrage plus rapide).
 * <p>
 * Il vérifie aussi que le changelog Liquibase correspond à l'entité (ddl-auto=validate)
 * et que les contraintes uniques existent vraiment en base.
 * Chaque test tourne dans une transaction annulée à la fin : la base reste propre.
 */
@DataJpaTest
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE) // garder le PostgreSQL du conteneur
@Testcontainers
class UserRepositoryTest {

    @Container
    @ServiceConnection
    static PostgreSQLContainer postgres = new PostgreSQLContainer(DockerImageName.parse("postgres:17-alpine"));

    @Autowired
    UserRepository repository;

    @Test
    void saveGenereUnIdEtUneDateDeCreation() {
        User saved = repository.saveAndFlush(awa("kc-1", "awa@gmail.com"));

        assertThat(saved.getId()).isNotNull();
        assertThat(saved.getCreatedAt()).isNotNull();
        assertThat(saved.getPhone()).isEqualTo("+221771234567");
    }

    @Test
    void existsByEmailEtExistsByKeycloakId() {
        repository.saveAndFlush(awa("kc-1", "awa@gmail.com"));

        assertThat(repository.existsByEmail("awa@gmail.com")).isTrue();
        assertThat(repository.existsByEmail("autre@gmail.com")).isFalse();
        assertThat(repository.existsByKeycloakId("kc-1")).isTrue();
        assertThat(repository.existsByKeycloakId("kc-2")).isFalse();
    }

    @Test
    void deuxUtilisateursNePeuventPasAvoirLeMemeEmail() {
        repository.saveAndFlush(awa("kc-1", "awa@gmail.com"));

        assertThatThrownBy(() -> repository.saveAndFlush(awa("kc-2", "awa@gmail.com")))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uk_users_email");
    }

    @Test
    void deuxUtilisateursNePeuventPasAvoirLeMemeKeycloakId() {
        repository.saveAndFlush(awa("kc-1", "awa@gmail.com"));

        assertThatThrownBy(() -> repository.saveAndFlush(awa("kc-1", "autre@gmail.com")))
                .isInstanceOf(DataIntegrityViolationException.class)
                .hasMessageContaining("uk_users_keycloak_id");
    }

    private static User awa(String keycloakId, String email) {
        return User.register(keycloakId, "Awa", "Diop", email, "77 123 45 67");
    }
}
