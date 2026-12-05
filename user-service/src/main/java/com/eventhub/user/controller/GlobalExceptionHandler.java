package com.eventhub.user.controller;

import com.eventhub.user.domain.InvalidUserDataException;
import com.eventhub.user.service.EmailDejaUtiliseException;
import com.eventhub.user.service.ErreurAdminApiKeycloakException;
import com.eventhub.user.service.IdentifiantsInvalidesException;
import com.eventhub.user.service.MotDePasseRefuseException;
import com.eventhub.user.service.ProfilIntrouvableException;
import com.eventhub.user.service.PasswordMismatchException;
import lombok.extern.slf4j.Slf4j;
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
@Slf4j
@RestControllerAdvice
public class GlobalExceptionHandler {

    /** Une règle de l'entité User est violée (nom vide, téléphone invalide...) : faute du client. */
    @ExceptionHandler(InvalidUserDataException.class)
    ProblemDetail handleInvalidUserData(InvalidUserDataException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    /** password et confirmPassword différents (vérifié dans UserService) : 400. */
    @ExceptionHandler(PasswordMismatchException.class)
    ProblemDetail handlePasswordMismatch(PasswordMismatchException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    /** Mot de passe refusé par la politique de mots de passe du realm Keycloak : 400. */
    @ExceptionHandler(MotDePasseRefuseException.class)
    ProblemDetail handleMotDePasseRefuse(MotDePasseRefuseException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.BAD_REQUEST, ex.getMessage());
    }

    /** Connexion refusée par Keycloak (email ou mot de passe incorrect) : 401. */
    @ExceptionHandler(IdentifiantsInvalidesException.class)
    ProblemDetail handleIdentifiantsInvalides(IdentifiantsInvalidesException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.UNAUTHORIZED, ex.getMessage());
    }

    /** Compte Keycloak valide mais sans profil dans notre base : 403. */
    @ExceptionHandler(ProfilIntrouvableException.class)
    ProblemDetail handleProfilIntrouvable(ProfilIntrouvableException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.FORBIDDEN, ex.getMessage());
    }

    /** Email déjà pris, détecté par existsByEmail ou par Keycloak (409 à la création du compte). */
    @ExceptionHandler(EmailDejaUtiliseException.class)
    ProblemDetail handleEmailAlreadyUsed(EmailDejaUtiliseException ex) {
        return ProblemDetail.forStatusAndDetail(HttpStatus.CONFLICT, ex.getMessage());
    }

    /**
     * Keycloak est injoignable ou répond mal : 503 Service Unavailable (le client peut réessayer plus tard).
     * Le détail technique va dans les logs, pas dans la réponse : inutile de révéler notre infrastructure.
     */
    @ExceptionHandler(ErreurAdminApiKeycloakException.class)
    ProblemDetail handleKeycloak(ErreurAdminApiKeycloakException ex) {
        log.error("Erreur lors d'un appel à Keycloak", ex);
        return ProblemDetail.forStatusAndDetail(HttpStatus.SERVICE_UNAVAILABLE,
                "le service d'authentification est momentanément indisponible, réessayez plus tard");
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
