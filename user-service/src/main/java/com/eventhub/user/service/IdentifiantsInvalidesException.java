package com.eventhub.user.service;

/**
 * Keycloak a refusé la connexion (email ou mot de passe faux, compte désactivé...) : réponse HTTP 401.
 * Le message est volontairement le même dans tous les cas : un message différent permettrait
 * à un attaquant de deviner quels emails ont un compte.
 */
public class IdentifiantsInvalidesException extends RuntimeException {

    public IdentifiantsInvalidesException() {
        super("email ou mot de passe incorrect");
    }
}
