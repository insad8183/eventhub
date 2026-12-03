package com.eventhub.user.controller;

import com.eventhub.user.domain.InvalidUserDataException;
import org.hibernate.exception.ConstraintViolationException;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.ProblemDetail;

import java.sql.SQLException;

import static org.assertj.core.api.Assertions.assertThat;

/** Test unitaire du gestionnaire d'erreurs : on lui donne une exception, on vérifie la réponse. */
class GlobalExceptionHandlerTest {

    private final GlobalExceptionHandler handler = new GlobalExceptionHandler();

    @Test
    void unEmailEnDoubleDonne409AvecUnMessageClair() {
        ProblemDetail problem = handler.handleDataIntegrityViolation(violationOf("uk_users_email"));

        assertThat(problem.getStatus()).isEqualTo(409);
        assertThat(problem.getDetail()).isEqualTo("cet email est déjà utilisé");
    }

    @Test
    void unKeycloakIdEnDoubleDonne409() {
        ProblemDetail problem = handler.handleDataIntegrityViolation(violationOf("uk_users_keycloak_id"));

        assertThat(problem.getStatus()).isEqualTo(409);
        assertThat(problem.getDetail()).isEqualTo("cet utilisateur Keycloak est déjà enregistré");
    }

    @Test
    void uneAutreContrainteDonne409AvecUnMessageGenerique() {
        ProblemDetail problem = handler.handleDataIntegrityViolation(
                new DataIntegrityViolationException("erreur sans cause Hibernate"));

        assertThat(problem.getStatus()).isEqualTo(409);
        assertThat(problem.getDetail()).contains("contrainte");
    }

    @Test
    void uneDonneeInvalideDeLEntiteDonne400() {
        ProblemDetail problem = handler.handleInvalidUserData(new InvalidUserDataException("firstName ne doit pas être vide"));

        assertThat(problem.getStatus()).isEqualTo(400);
        assertThat(problem.getDetail()).isEqualTo("firstName ne doit pas être vide");
    }

    private static DataIntegrityViolationException violationOf(String constraint) {
        var cause = new ConstraintViolationException("duplicate key", new SQLException("duplicate key"), constraint);
        return new DataIntegrityViolationException("could not execute statement", cause);
    }
}
