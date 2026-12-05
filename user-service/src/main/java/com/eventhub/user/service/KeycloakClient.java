package com.eventhub.user.service;

import com.eventhub.user.config.ApplicationProperties;
import com.eventhub.user.service.dto.KeycloakTokenRequestDTO;
import com.eventhub.user.service.dto.KeycloakUserRequestDTO;
import com.eventhub.user.service.dto.OAuthIdpTokenResponseDTO;
import com.eventhub.user.service.dto.UserRequestDto;
import lombok.extern.slf4j.Slf4j;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.stereotype.Component;
import org.springframework.util.LinkedMultiValueMap;
import org.springframework.util.MultiValueMap;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.net.URI;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.Optional;

/**
 * Gère les appels entre user-service et Keycloak.
 * <p>
 * Pour utiliser l'API d'administration de Keycloak (créer, supprimer des utilisateurs, assigner des rôles),
 * il faut d'abord un <b>token admin</b> ({@link #obtenirTokenAdmin()}). On l'obtient avec le client
 * "user-service-admin" du realm : il s'authentifie avec son id et son secret, sans utilisateur humain
 * (flux OAuth2 "client_credentials"). Ce token est ensuite passé à chaque méthode d'administration.
 * <p>
 * Toutes les URL viennent de application.yml (bloc "keycloak", lu par {@link ApplicationProperties}).
 */
@Slf4j
@Component
public class KeycloakClient {

    /** On renouvelle le token un peu AVANT son expiration, pour qu'il n'expire pas pendant un appel. */
    private static final Duration MARGE_SECURITE_EXPIRATION = Duration.ofSeconds(30);

    private final RestClient restClient;
    private final ApplicationProperties applicationProperties;

    /** Token admin gardé en mémoire tant qu'il est valide : inutile d'en redemander un à chaque appel. */
    private TokenAdminEnCache tokenAdminEnCache;

    /**
     * Le RestClient.Builder est fourni par Spring Boot, déjà configuré (conversion JSON, délais
     * spring.http.clients.*). Pas de baseUrl : chaque appel utilise une URL complète venant de application.yml.
     */
    public KeycloakClient(RestClient.Builder restClientBuilder, ApplicationProperties applicationProperties) {
        this.restClient = restClientBuilder.build();
        this.applicationProperties = applicationProperties;
    }

    // ------------------------------------------------------------------------------------------
    // Token admin
    // ------------------------------------------------------------------------------------------

    /**
     * Retourne un token admin valide : celui en cache s'il n'a pas expiré, sinon un nouveau demandé à Keycloak.
     * <p>
     * synchronized : si deux requêtes arrivent en même temps, une seule demande de token part vers Keycloak.
     *
     * @throws ErreurAdminApiKeycloakException Keycloak injoignable, client admin refusé (mauvais secret), réponse vide
     */
    public synchronized String obtenirTokenAdmin() {
        if (tokenAdminEnCache != null && tokenAdminEnCache.estEncoreValide()) {
            return tokenAdminEnCache.accessToken();
        }

        KeycloakTokenRequestDTO requeteToken = KeycloakTokenRequestDTO.pourClientCredentials(
                applicationProperties.getClientId(),
                applicationProperties.getClientSecret()
        );
        OAuthIdpTokenResponseDTO reponse;
        try {
            reponse = demanderToken(requeteToken);
        } catch (RestClientResponseException ex) {
            // Keycloak a répondu une erreur : ex. 401 "invalid_client" si le secret admin est faux
            log.error("Keycloak a refusé le token admin ({}) : {}", ex.getStatusCode(), ex.getResponseBodyAsString());
            throw new ErreurAdminApiKeycloakException("Impossible d'obtenir le token admin Keycloak", ex);
        } catch (RestClientException ex) {
            // Pas de réponse du tout : Keycloak arrêté, délai dépassé...
            throw new ErreurAdminApiKeycloakException("Keycloak injoignable (token admin)", ex);
        }
        verifierReponseToken(reponse);
        // expires_in est en secondes ; on retire la marge pour renouveler le token avant qu'il expire
        Instant expiration = Instant.now().plusSeconds(reponse.getExpiresIn()).minus(MARGE_SECURITE_EXPIRATION);
        tokenAdminEnCache = new TokenAdminEnCache(reponse.getAccessToken(), expiration);
        return tokenAdminEnCache.accessToken();
    }

    /**
     * Envoie la demande de token à Keycloak (POST sur keycloak.kcurl), avec un corps au format
     * formulaire (application/x-www-form-urlencoded), comme l'exige OAuth2.
     */
    private OAuthIdpTokenResponseDTO demanderToken(KeycloakTokenRequestDTO requeteToken) {
        return restClient
                .post()
                .uri(applicationProperties.getKcurl())
                .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                .body(requeteToken.toFormData())
                .retrieve()
                .body(OAuthIdpTokenResponseDTO.class);
    }

    /** Une réponse 200 sans access_token est anormale : on échoue clairement plutôt qu'avec un NullPointerException. */
    private void verifierReponseToken(OAuthIdpTokenResponseDTO reponse) {
        if (reponse == null || reponse.getAccessToken() == null) {
            throw new ErreurAdminApiKeycloakException("Réponse de Keycloak sans access_token");
        }
    }

    // ------------------------------------------------------------------------------------------
    // Connexion
    // ------------------------------------------------------------------------------------------

    /**
     * Connecte un utilisateur : Keycloak vérifie l'email (= username) et le mot de passe, puis renvoie
     * ses tokens. On utilise le client "eventhub-gateway" (flux "password"), pas le client admin.
     * Le mot de passe n'est ni stocké ni loggé : il est seulement transmis à Keycloak.
     * <p>
     * Le champ "error" de la réponse de Keycloak distingue la faute de l'utilisateur de la nôtre :
     * <ul>
     *   <li>"invalid_grant" : mot de passe faux, compte désactivé... -> 401 "email ou mot de passe incorrect"
     *       (même message dans tous les cas, pour ne pas révéler quels emails existent) ;</li>
     *   <li>"invalid_client", "unauthorized_client"... : NOTRE configuration est fausse (secret du client,
     *       direct access grants désactivé) -> erreur technique loggée, et non "mot de passe incorrect".</li>
     * </ul>
     *
     * @throws IdentifiantsInvalidesException  connexion refusée (401)
     * @throws ErreurAdminApiKeycloakException Keycloak injoignable ou mal configuré (503)
     */
    public OAuthIdpTokenResponseDTO connexion(String email, String motDePasse) {
        KeycloakTokenRequestDTO requeteToken = KeycloakTokenRequestDTO.pourPassword(
                applicationProperties.getLoginClientId(),
                applicationProperties.getLoginClientSecret(),
                email,
                motDePasse
        );
        OAuthIdpTokenResponseDTO reponse;
        try {
            reponse = demanderToken(requeteToken);
        } catch (RestClientResponseException ex) {
            String corps = ex.getResponseBodyAsString();
            if (corps != null && corps.contains("\"invalid_grant\"")) {
                throw new IdentifiantsInvalidesException();
            }
            log.error("Keycloak a répondu {} à la connexion : {}", ex.getStatusCode(), corps);
            throw new ErreurAdminApiKeycloakException("Échec de la connexion auprès de Keycloak", ex);
        } catch (RestClientException ex) {
            throw new ErreurAdminApiKeycloakException("Keycloak injoignable (connexion)", ex);
        }
        verifierReponseToken(reponse);
        return reponse;
    }

    /**
     * Ferme la session Keycloak ouverte par une connexion, à partir de son refresh token
     * (POST sur keycloak.logout-url). Les tokens de cette session deviennent inutilisables.
     * <p>
     * "Best effort" : si la déconnexion échoue, on log un avertissement sans lever d'erreur ;
     * la session expirera d'elle-même.
     */
    public void deconnexion(String refreshToken) {
        MultiValueMap<String, String> formulaire = new LinkedMultiValueMap<>();
        formulaire.add("client_id", applicationProperties.getLoginClientId());
        formulaire.add("client_secret", applicationProperties.getLoginClientSecret());
        formulaire.add("refresh_token", refreshToken);
        try {
            restClient
                    .post()
                    .uri(applicationProperties.getLogoutUrl())
                    .contentType(MediaType.APPLICATION_FORM_URLENCODED)
                    .body(formulaire)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientException ex) {
            log.warn("Impossible de fermer la session Keycloak : {}", ex.getMessage());
        }
    }

    // ------------------------------------------------------------------------------------------
    // Utilisateurs
    // ------------------------------------------------------------------------------------------

    /**
     * Crée le compte dans Keycloak (avec son mot de passe) et retourne son id, le futur "sub" des JWT.
     *
     * @throws EmailDejaUtiliseException       409 : un compte avec cet email existe déjà dans Keycloak
     * @throws MotDePasseRefuseException       400 : mot de passe refusé par la politique du realm
     * @throws ErreurAdminApiKeycloakException toute autre erreur renvoyée par Keycloak
     */
    public String creerUtilisateur(UserRequestDto dto, String tokenAdmin) {
        try {
            ResponseEntity<Void> reponse = restClient
                    .post()
                    .uri(applicationProperties.getCreateUser())
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenAdmin)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(new KeycloakUserRequestDTO(dto))
                    .retrieve()
                    .toBodilessEntity();

            return extraireIdDepuisLocation(reponse.getHeaders().getLocation());
        } catch (RestClientResponseException ex) {
            String corps = ex.getResponseBodyAsString();
            // 409 : compte créé entre notre vérification et cet appel (deux inscriptions simultanées)
            if (ex.getStatusCode().value() == 409) {
                throw new EmailDejaUtiliseException(dto.email());
            }
            // 400 : refus de la politique de mots de passe du realm (ex. mot de passe identique à l'email)
            if (ex.getStatusCode().value() == 400 && corps != null && corps.contains("invalidPassword")) {
                throw new MotDePasseRefuseException();
            }
            log.error("Keycloak a répondu {} : {}", ex.getStatusCode(), corps);
            throw new ErreurAdminApiKeycloakException("Échec de la création de l'utilisateur dans Keycloak", ex);
        } catch (RestClientException ex) {
            // Pas de réponse du tout (Keycloak arrêté, délai dépassé) : RestClientResponseException n'est pas levée
            throw new ErreurAdminApiKeycloakException("Keycloak injoignable (création de l'utilisateur)", ex);
        }
    }

    /**
     * Keycloak répond "201 Created" SANS corps : l'id du nouvel utilisateur se trouve uniquement
     * dans l'en-tête Location, ex. http://localhost:8180/admin/realms/eventhub/users/{id}.
     * On prend donc le dernier segment de cette URL.
     */
    private String extraireIdDepuisLocation(URI location) {
        if (location == null) {
            throw new ErreurAdminApiKeycloakException("Keycloak n'a pas renvoyé l'en-tête Location après la création");
        }
        String chemin = location.getPath();
        String id = chemin.substring(chemin.lastIndexOf('/') + 1);
        if (id.isBlank()) {
            throw new ErreurAdminApiKeycloakException("id utilisateur absent de l'en-tête Location : " + location);
        }
        return id;
    }

    /**
     * Cherche un compte Keycloak par son email exact (GET .../users?email=...&exact=true).
     * Sert à retrouver un compte créé alors que la réponse de Keycloak ne nous est jamais parvenue
     * (délai dépassé) : sans cela, ce compte resterait orphelin.
     * <p>
     * L'email est passé en variable d'URI ({email}) : RestClient l'encode (le "+" ou "@" ne cassent pas l'URL).
     *
     * @return le compte trouvé (id et date de création), ou Optional.empty() s'il n'existe pas
     */
    public Optional<CompteKeycloak> rechercherUtilisateurParEmail(String email, String tokenAdmin) {
        try {
            List<Map<String, Object>> comptes = restClient
                    .get()
                    .uri(applicationProperties.getCreateUser() + "?email={email}&exact=true", email)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenAdmin)
                    .retrieve()
                    .body(new ParameterizedTypeReference<List<Map<String, Object>>>() {});
            if (comptes == null || comptes.isEmpty()) {
                return Optional.empty();
            }
            Map<String, Object> compte = comptes.get(0);
            // createdTimestamp : date de création en millisecondes depuis 1970
            Instant creeLe = (compte.get("createdTimestamp") instanceof Number n)
                    ? Instant.ofEpochMilli(n.longValue())
                    : null;
            return Optional.of(new CompteKeycloak((String) compte.get("id"), creeLe));
        } catch (RestClientException ex) {
            throw new ErreurAdminApiKeycloakException("Échec de la recherche de l'utilisateur dans Keycloak", ex);
        }
    }

    /**
     * Compte trouvé dans Keycloak.
     *
     * @param id     identifiant Keycloak (le "sub" des JWT)
     * @param creeLe date de création du compte (null si Keycloak ne l'a pas fournie)
     */
    public record CompteKeycloak(String id, Instant creeLe) {
    }

    /**
     * Supprime le compte Keycloak. Sert notamment de rollback si l'enregistrement en base échoue
     * après la création dans Keycloak.
     */
    public void supprimerUtilisateur(String keycloakId, String tokenAdmin) {
        try {
            restClient
                    .delete()
                    .uri(applicationProperties.getCreateUser() + "/" + keycloakId)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenAdmin)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientResponseException ex) {
            throw new ErreurAdminApiKeycloakException("Échec de la suppression de l'utilisateur dans Keycloak : " + keycloakId, ex);
        } catch (RestClientException ex) {
            throw new ErreurAdminApiKeycloakException("Keycloak injoignable (suppression de l'utilisateur " + keycloakId + ")", ex);
        }
    }

    // ------------------------------------------------------------------------------------------
    // Rôles
    // ------------------------------------------------------------------------------------------

    /**
     * Assigne un rôle du realm (USER, ORGANIZER, ADMIN) à un utilisateur ; il apparaîtra dans
     * realm_access.roles de ses prochains JWT.
     * <p>
     * Deux appels, car Keycloak attend la représentation complète du rôle (avec son id interne) :
     * 1) GET du rôle par son nom ; 2) POST de ce rôle dans les "role-mappings" de l'utilisateur.
     * ParameterizedTypeReference : indique à Jackson le type générique exact (Map<String, Object>),
     * qu'on ne peut pas écrire avec ".class".
     */
    public void assignerRoleAUtilisateur(String keycloakId, String nomRole, String tokenAdmin) {
        try {
            Map<String, Object> representationRole = restClient
                    .get()
                    .uri(applicationProperties.getRolesUrl() + "/" + nomRole)
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenAdmin)
                    .retrieve()
                    .body(new ParameterizedTypeReference<Map<String, Object>>() {});

            restClient
                    .post()
                    .uri(applicationProperties.getCreateUser() + "/" + keycloakId + "/role-mappings/realm")
                    .header(HttpHeaders.AUTHORIZATION, "Bearer " + tokenAdmin)
                    .contentType(MediaType.APPLICATION_JSON)
                    .body(List.of(representationRole))
                    .retrieve()
                    .toBodilessEntity();
        } catch (RestClientResponseException ex) {
            throw new ErreurAdminApiKeycloakException(
                    "Échec de l'assignation du rôle '%s' dans Keycloak (HTTP %d) : %s".formatted(
                            nomRole,
                            ex.getStatusCode().value(),
                            ex.getResponseBodyAsString()
                    ),
                    ex
            );
        } catch (RestClientException ex) {
            throw new ErreurAdminApiKeycloakException("Keycloak injoignable (assignation du rôle '" + nomRole + "')", ex);
        }
    }

    /**
     * Token admin en mémoire avec sa date d'expiration.
     * Record privé : il ne sert qu'à l'intérieur de cette classe.
     */
    private record TokenAdminEnCache(String accessToken, Instant expiration) {

        boolean estEncoreValide() {
            return Instant.now().isBefore(expiration);
        }

        /** Le token donne des droits d'administration : jamais dans les logs. */
        @Override
        public String toString() {
            return "TokenAdminEnCache{accessToken='****', expiration=" + expiration + '}';
        }
    }
}
