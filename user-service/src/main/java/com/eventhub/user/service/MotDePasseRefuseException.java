package com.eventhub.user.service;

/**
 * Keycloak a refusé le mot de passe : il ne respecte pas la politique de mots de passe du realm
 * (ex. identique à l'email). Faute du client : réponse HTTP 400.
 */
public class MotDePasseRefuseException extends RuntimeException {

    public MotDePasseRefuseException() {
        super("le mot de passe est refusé par la politique de sécurité");
    }
}
