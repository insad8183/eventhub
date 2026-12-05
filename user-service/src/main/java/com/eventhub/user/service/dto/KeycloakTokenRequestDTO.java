package com.eventhub.user.service.dto;

import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;

/**
 * Demande de token envoyée au endpoint OAuth2 de Keycloak (/protocol/openid-connect/token).
 * <p>
 * On ne fabrique pas ce DTO avec "new" directement : on passe par une méthode de fabrique
 * ({@link #pourClientCredentials}, {@link #pourPassword}) qui remplit correctement le grant_type
 * et les champs selon le cas d'usage.
 *
 * @param grantType    type de flux OAuth2 ("client_credentials" ou "password")
 * @param clientId     id du client Keycloak
 * @param clientSecret secret du client Keycloak (jamais dans les logs)
 * @param username     email de l'utilisateur (flux "password" uniquement, sinon null)
 * @param password     mot de passe de l'utilisateur (flux "password" uniquement, jamais dans les logs)
 */
public record KeycloakTokenRequestDTO(String grantType, String clientId, String clientSecret,
                                      String username, String password) {

    /**
     * Demande de token "client_credentials" : le client s'authentifie lui-même avec son id et son secret,
     * sans utilisateur humain (machine à machine). C'est le cas du token admin.
     */
    public static KeycloakTokenRequestDTO pourClientCredentials(String clientId, String clientSecret) {
        return new KeycloakTokenRequestDTO("client_credentials", clientId, clientSecret, null, null);
    }

    /**
     * Demande de token "password" : un utilisateur se connecte avec son email et son mot de passe.
     * Keycloak les vérifie et renvoie les tokens de CET utilisateur (avec ses rôles).
     */
    public static KeycloakTokenRequestDTO pourPassword(String clientId, String clientSecret,
                                                       String username, String password) {
        return new KeycloakTokenRequestDTO("password", clientId, clientSecret, username, password);
    }

    /**
     * Keycloak n'attend pas du JSON mais un formulaire (application/x-www-form-urlencoded),
     * comme l'impose la spécification OAuth2 : grant_type=...&client_id=...&client_secret=...
     * username et password ne sont ajoutés que pour le flux "password".
     */
    public MultiValueMap<String, String> toFormData() {
        MultiValueMap<String, String> formulaire = new LinkedMultiValueMap<>();
        formulaire.add("grant_type", grantType);
        formulaire.add("client_id", clientId);
        formulaire.add("client_secret", clientSecret);
        if (username != null) {
            formulaire.add("username", username);
        }
        if (password != null) {
            formulaire.add("password", password);
        }
        return formulaire;
    }

    /** Un record affiche tous ses champs : on masque le secret et le mot de passe. */
    @Override
    public String toString() {
        return "KeycloakTokenRequestDTO{grantType='" + grantType + "', clientId='" + clientId
                + "', clientSecret='****', username='" + username + "', password='****'}";
    }
}
