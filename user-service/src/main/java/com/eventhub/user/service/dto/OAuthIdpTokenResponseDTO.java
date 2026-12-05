package com.eventhub.user.service.dto;

import com.fasterxml.jackson.annotation.JsonIgnoreProperties;
import com.fasterxml.jackson.annotation.JsonProperty;
import lombok.Getter;
import lombok.NoArgsConstructor;

/**
 * Réponse JSON du endpoint token de Keycloak (le fournisseur d'identité, "IdP").
 * <p>
 * Keycloak écrit les noms en snake_case ("access_token") : @JsonProperty fait le lien avec nos champs.
 * ignoreUnknown = true : la réponse contient d'autres champs (token_type, scope...) qu'on ignore.
 * <p>
 * Le constructeur sans argument permet à Jackson de créer l'objet puis de remplir les champs.
 */
@Getter
@NoArgsConstructor
@JsonIgnoreProperties(ignoreUnknown = true)
public class OAuthIdpTokenResponseDTO {

    /** Le JWT à mettre dans l'en-tête "Authorization: Bearer ..." de chaque requête. */
    @JsonProperty("access_token")
    private String accessToken;

    /** Durée de validité de l'access token, en secondes (900 dans le realm eventhub). */
    @JsonProperty("expires_in")
    private long expiresIn;

    /**
     * Connexion d'un utilisateur uniquement (absent pour le token admin) : permet d'obtenir
     * un nouvel access token sans redemander le mot de passe.
     */
    @JsonProperty("refresh_token")
    private String refreshToken;

    /** Durée de validité du refresh token, en secondes. */
    @JsonProperty("refresh_expires_in")
    private long refreshExpiresIn;

    /** Toujours "Bearer". */
    @JsonProperty("token_type")
    private String tokenType;

    /** Les tokens donnent accès au compte : jamais dans les logs. */
    @Override
    public String toString() {
        return "OAuthIdpTokenResponseDTO{accessToken='****', expiresIn=" + expiresIn
                + ", refreshToken='****', refreshExpiresIn=" + refreshExpiresIn + ", tokenType='" + tokenType + "'}";
    }
}
