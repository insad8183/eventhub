package com.eventhub.user.config;

import jakarta.validation.constraints.NotBlank;
import lombok.Getter;
import lombok.Setter;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.validation.annotation.Validated;

/**
 * Paramètres Keycloak lus depuis le bloc "keycloak" de application.yml.
 * Spring Boot remplit chaque champ avec la clé correspondante (create-user -> createUser, etc.)
 * en appelant les setters générés par Lombok ; le code les lit avec les getters (getKcurl()...).
 * <p>
 * {@code @Validated} + {@code @NotBlank} : si une valeur manque, l'application refuse de démarrer
 * avec un message clair, au lieu d'échouer plus tard au premier appel à Keycloak.
 */
@Getter
@Setter
@Validated
@ConfigurationProperties(prefix = "keycloak")
public class ApplicationProperties {

    /** URL du endpoint qui délivre les tokens (.../realms/eventhub/protocol/openid-connect/token). */
    @NotBlank
    private String kcurl;

    /** URL du endpoint qui ferme une session (.../realms/eventhub/protocol/openid-connect/logout). */
    @NotBlank
    private String logoutUrl;

    /** URL de l'API d'administration des utilisateurs (.../admin/realms/eventhub/users). */
    @NotBlank
    private String createUser;

    /** URL de l'API d'administration des rôles du realm (.../admin/realms/eventhub/roles). */
    @NotBlank
    private String rolesUrl;

    /** Client confidentiel avec compte de service : user-service-admin. */
    @NotBlank
    private String clientId;

    /** Secret de ce client (ne jamais le logger). */
    @NotBlank
    private String clientSecret;

    /** Client de connexion des utilisateurs (flux "password") : eventhub-gateway. */
    @NotBlank
    private String loginClientId;

    /** Secret du client de connexion (ne jamais le logger). */
    @NotBlank
    private String loginClientSecret;

    /** Les secrets n'apparaissent jamais dans les logs. */
    @Override
    public String toString() {
        return "ApplicationProperties{kcurl='" + kcurl + "', logoutUrl='" + logoutUrl + "', createUser='" + createUser + "', rolesUrl='" + rolesUrl
                + "', clientId='" + clientId + "', clientSecret='****', loginClientId='" + loginClientId
                + "', loginClientSecret='****'}";
    }
}
