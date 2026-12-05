package com.eventhub.user.service;

/**
 * L'utilisateur a un compte Keycloak valide mais aucun profil dans notre base users_db :
 * les deux systèmes ne sont pas cohérents, on refuse la connexion (HTTP 403).
 */
public class ProfilIntrouvableException extends RuntimeException {

    public ProfilIntrouvableException() {
        super("votre compte n'est pas complètement enregistré, contactez le support");
    }
}
