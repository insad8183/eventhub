package com.eventhub.user.controller;

import com.eventhub.user.domain.InvalidUserDataException;
import org.hibernate.exception.ConstraintViolationException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.http.ProblemDetail;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;

/**
 * Traduit les exceptions en réponses HTTP propres, au format standard "Problem Details" (RFC 9457) :
 * {"type": ..., "title": "Conflict", "status": 409, "detail": "..."}.
 * Sans cette classe, ces erreurs arriveraient au client sous forme de 500 générique.
 * <p>
 * Les erreurs de validation des DTO (@Valid -> 400) utilisent déjà ce format grâce à
 * spring.mvc.problemdetails.enabled=true dans application.yml.
 */
@RestControllerAdvice
public class GlobalExceptionHandler {

    /** Une règle de l'entité User est violée (nom vide, téléphone invalide...) : faute du client. */
    @ExceptionHandler(InvalidUserDataException.class)
    ProblemDetail handleInvalidUserData(InvalidUserDataException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    /**
     * Une contrainte de la base est violée. Cas typique : deux inscriptions simultanées avec
     * le même email passent toutes les deux existsByEmail, puis le second INSERT heurte
     * la contrainte unique uk_users_email. On répond 409 Conflict avec un message clair.
     */
    @ExceptionHandler(DataIntegrityViolationException.class)
    ProblemDetail handleDataIntegrityViolation(DataIntegrityViolationException ex) {
        String detail = switch (constraintName(ex)) {
            case "uk_users_email" -> "cet email est déjà utilisé";
            case "uk_users_keycloak_id" -> "cet utilisateur Keycloak est déjà enregistré";
            default -> "la requête viole une contrainte d'intégrité des données";
        };
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, detail);
    }

    /** Nom de la contrainte violée, fourni par Hibernate (les noms sont fixés dans le changelog Liquibase). */
    private static String constraintName(DataIntegrityViolationException ex) {
        for (Throwable cause = ex; cause != null; cause = cause.getCause()) {
            if (cause instanceof ConstraintViolationException cve && cve.getConstraintName() != null) {
                return cve.getConstraintName().toLowerCase();
            }
        }
        return "";
    }
}
