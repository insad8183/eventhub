package com.eventhub.user.service;

/**
 * Erreur TECHNIQUE lors d'un appel à l'API d'administration de Keycloak (Keycloak arrêté,
 * réponse 5xx, réponse inattendue...). Ce n'est pas la faute du client :
 * GlobalExceptionHandler répond 503 (service indisponible) sans exposer le détail interne.
 */
public class ErreurAdminApiKeycloakException extends RuntimeException {

    public ErreurAdminApiKeycloakException(String message) {
        super(message);
    }

    public ErreurAdminApiKeycloakException(String message, Throwable cause) {
        super(message, cause);
    }
}
