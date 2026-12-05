package com.eventhub.user.service;

import com.eventhub.user.config.ApplicationProperties;
import com.eventhub.user.domain.UtilisateurRole;
import com.eventhub.user.service.dto.OAuthIdpTokenResponseDTO;
import com.eventhub.user.service.dto.UserRequestDto;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

import java.io.IOException;
import java.net.URI;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.hamcrest.Matchers.containsString;
import static org.springframework.http.HttpMethod.DELETE;
import static org.springframework.http.HttpMethod.GET;
import static org.springframework.http.HttpMethod.POST;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.content;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withCreatedEntity;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withException;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withNoContent;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withStatus;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

/**
 * Test de KeycloakClient SANS Keycloak : MockRestServiceServer intercepte les requêtes du RestClient,
 * vérifie qu'elles sont correctes (URL, méthode, en-têtes, corps) et renvoie des réponses simulées.
 * Les attentes sont vérifiées dans l'ordre où elles sont déclarées.
 */
class KeycloakClientTest {

    private static final String BASE = "http://keycloak.test";
    private static final String TOKEN_URL = BASE + "/realms/eventhub/protocol/openid-connect/token";
    private static final String LOGOUT_URL = BASE + "/realms/eventhub/protocol/openid-connect/logout";
    private static final String USERS_URL = BASE + "/admin/realms/eventhub/users";
    private static final String ROLES_URL = BASE + "/admin/realms/eventhub/roles";

    private MockRestServiceServer server;
    private KeycloakClient client;

    @BeforeEach
    void setUp() {
        RestClient.Builder builder = RestClient.builder();
        server = MockRestServiceServer.bindTo(builder).build();
        client = new KeycloakClient(builder, properties());
    }

    // ----- Token admin -----

    @Test
    void obtenirTokenAdminEnvoieLesIdentifiantsDuClientAdmin() {
        server.expect(requestTo(TOKEN_URL))
                .andExpect(method(POST))
                .andExpect(content().contentTypeCompatibleWith(MediaType.APPLICATION_FORM_URLENCODED))
                .andExpect(content().string(containsString("grant_type=client_credentials")))
                .andExpect(content().string(containsString("client_id=user-service-admin")))
                .andRespond(tokenJson("admin-token", 300));

        assertThat(client.obtenirTokenAdmin()).isEqualTo("admin-token");
        server.verify();
    }

    @Test
    void leTokenAdminEstReutiliseTantQuIlEstValide() {
        server.expect(requestTo(TOKEN_URL)).andRespond(tokenJson("admin-token", 300)); // UNE seule demande

        client.obtenirTokenAdmin();
        assertThat(client.obtenirTokenAdmin()).isEqualTo("admin-token");
        server.verify();
    }

    @Test
    void unSecretAdminRefuseDevientErreurAdminApi() {
        server.expect(requestTo(TOKEN_URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED)
                .contentType(MediaType.APPLICATION_JSON).body("{\"error\":\"invalid_client\"}"));

        assertThatThrownBy(() -> client.obtenirTokenAdmin()).isInstanceOf(ErreurAdminApiKeycloakException.class);
    }

    @Test
    void keycloakInjoignableDevientErreurAdminApi() {
        server.expect(requestTo(TOKEN_URL)).andRespond(withException(new IOException("Connection refused")));

        assertThatThrownBy(() -> client.obtenirTokenAdmin()).isInstanceOf(ErreurAdminApiKeycloakException.class);
    }

    @Test
    void uneReponseSansAccessTokenDevientErreurAdminApi() {
        server.expect(requestTo(TOKEN_URL)).andRespond(withSuccess("{}", MediaType.APPLICATION_JSON));

        assertThatThrownBy(() -> client.obtenirTokenAdmin()).isInstanceOf(ErreurAdminApiKeycloakException.class);
    }

    // ----- Connexion -----

    @Test
    void connexionRenvoieLesTokensDeLUtilisateur() {
        server.expect(requestTo(TOKEN_URL))
                .andExpect(content().string(containsString("grant_type=password")))
                .andExpect(content().string(containsString("client_id=eventhub-gateway")))
                .andExpect(content().string(containsString("username=awa%40gmail.com")))
                .andRespond(withSuccess("{\"access_token\":\"user-token\",\"expires_in\":900,"
                        + "\"refresh_token\":\"refresh\",\"refresh_expires_in\":1800,\"token_type\":\"Bearer\"}",
                        MediaType.APPLICATION_JSON));

        OAuthIdpTokenResponseDTO tokens = client.connexion("awa@gmail.com", "Secret@123");

        assertThat(tokens.getAccessToken()).isEqualTo("user-token");
        assertThat(tokens.getRefreshToken()).isEqualTo("refresh");
        assertThat(tokens.getTokenType()).isEqualTo("Bearer");
    }

    @Test
    void unMauvaisMotDePasseDonneIdentifiantsInvalides() {
        server.expect(requestTo(TOKEN_URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"error\":\"invalid_grant\",\"error_description\":\"Invalid user credentials\"}"));

        assertThatThrownBy(() -> client.connexion("awa@gmail.com", "Faux@1234"))
                .isInstanceOf(IdentifiantsInvalidesException.class);
    }

    @Test
    void unSecretDeConnexionFauxNEstPasPrisPourUnMauvaisMotDePasse() {
        // 401 aussi, mais "invalid_client" : c'est NOTRE configuration qui est fausse
        server.expect(requestTo(TOKEN_URL)).andRespond(withStatus(HttpStatus.UNAUTHORIZED)
                .contentType(MediaType.APPLICATION_JSON).body("{\"error\":\"invalid_client\"}"));

        assertThatThrownBy(() -> client.connexion("awa@gmail.com", "Secret@123"))
                .isInstanceOf(ErreurAdminApiKeycloakException.class);
    }

    @Test
    void deconnexionEnvoieLeRefreshToken() {
        server.expect(requestTo(LOGOUT_URL))
                .andExpect(method(POST))
                .andExpect(content().string(containsString("refresh_token=refresh")))
                .andRespond(withNoContent());

        client.deconnexion("refresh");
        server.verify();
    }

    @Test
    void uneDeconnexionEnEchecNeLevePasDErreur() {
        server.expect(requestTo(LOGOUT_URL)).andRespond(withException(new IOException("Connection refused")));

        assertThatCode(() -> client.deconnexion("refresh")).doesNotThrowAnyException();
    }

    // ----- Utilisateurs -----

    @Test
    void creerUtilisateurEnvoieLeCompteEtRetourneLIdDeLEnTeteLocation() {
        server.expect(requestTo(USERS_URL))
                .andExpect(method(POST))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer admin-token"))
                .andExpect(jsonPath("$.username").value("awa@gmail.com"))
                .andExpect(jsonPath("$.firstName").value("Awa"))
                .andExpect(jsonPath("$.enabled").value(true))
                .andExpect(jsonPath("$.credentials[0].value").value("Secret@123"))
                .andExpect(jsonPath("$.credentials[0].temporary").value(false))
                .andRespond(withCreatedEntity(URI.create(USERS_URL + "/kc-123")));

        assertThat(client.creerUtilisateur(inscription(), "admin-token")).isEqualTo("kc-123");
        server.verify();
    }

    @Test
    void creerUtilisateurAvecUnEmailDejaPrisDansKeycloakDonneEmailDejaUtilise() {
        server.expect(requestTo(USERS_URL)).andRespond(withStatus(HttpStatus.CONFLICT));

        assertThatThrownBy(() -> client.creerUtilisateur(inscription(), "admin-token"))
                .isInstanceOf(EmailDejaUtiliseException.class);
    }

    @Test
    void creerUtilisateurAvecUnMotDePasseRefuseParLeRealmDonneMotDePasseRefuse() {
        server.expect(requestTo(USERS_URL)).andRespond(withStatus(HttpStatus.BAD_REQUEST)
                .contentType(MediaType.APPLICATION_JSON)
                .body("{\"error\":\"invalidPasswordNotEmailMessage\"}"));

        assertThatThrownBy(() -> client.creerUtilisateur(inscription(), "admin-token"))
                .isInstanceOf(MotDePasseRefuseException.class);
    }

    @Test
    void creerUtilisateurAvecKeycloakInjoignableDonneErreurAdminApi() {
        server.expect(requestTo(USERS_URL)).andRespond(withException(new IOException("Read timed out")));

        assertThatThrownBy(() -> client.creerUtilisateur(inscription(), "admin-token"))
                .isInstanceOf(ErreurAdminApiKeycloakException.class);
    }

    @Test
    void supprimerUtilisateurAppelleDeleteSurLeCompte() {
        server.expect(requestTo(USERS_URL + "/kc-123"))
                .andExpect(method(DELETE))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer admin-token"))
                .andRespond(withNoContent());

        client.supprimerUtilisateur("kc-123", "admin-token");
        server.verify();
    }

    @Test
    void supprimerUtilisateurAvecKeycloakInjoignableDonneErreurAdminApi() {
        server.expect(requestTo(USERS_URL + "/kc-123")).andRespond(withException(new IOException("Connection refused")));

        assertThatThrownBy(() -> client.supprimerUtilisateur("kc-123", "admin-token"))
                .isInstanceOf(ErreurAdminApiKeycloakException.class);
    }

    // ----- Rôles -----

    @Test
    void rechercherUtilisateurParEmailRetourneLIdEtLaDateDeCreation() {
        server.expect(requestTo(USERS_URL + "?email=awa%40gmail.com&exact=true"))
                .andExpect(method(GET))
                .andExpect(header(HttpHeaders.AUTHORIZATION, "Bearer admin-token"))
                .andRespond(withSuccess("[{\"id\":\"kc-123\",\"createdTimestamp\":1796449678162}]", MediaType.APPLICATION_JSON));

        var compte = client.rechercherUtilisateurParEmail("awa@gmail.com", "admin-token");

        assertThat(compte).isPresent();
        assertThat(compte.get().id()).isEqualTo("kc-123");
        assertThat(compte.get().creeLe()).isEqualTo(java.time.Instant.ofEpochMilli(1796449678162L));
    }

    @Test
    void rechercherUnEmailInconnuRetourneVide() {
        server.expect(requestTo(USERS_URL + "?email=inconnu%40gmail.com&exact=true"))
                .andRespond(withSuccess("[]", MediaType.APPLICATION_JSON));

        assertThat(client.rechercherUtilisateurParEmail("inconnu@gmail.com", "admin-token")).isEmpty();
    }

    @Test
    void assignerRoleLitLeRolePuisLAjouteALUtilisateur() {
        server.expect(requestTo(ROLES_URL + "/USER"))
                .andExpect(method(GET))
                .andRespond(withSuccess("{\"id\":\"role-id-1\",\"name\":\"USER\"}", MediaType.APPLICATION_JSON));
        server.expect(requestTo(USERS_URL + "/kc-123/role-mappings/realm"))
                .andExpect(method(POST))
                .andExpect(jsonPath("$[0].id").value("role-id-1"))
                .andExpect(jsonPath("$[0].name").value("USER"))
                .andRespond(withNoContent());

        client.assignerRoleAUtilisateur("kc-123", "USER", "admin-token");
        server.verify();
    }

    @Test
    void assignerUnRoleInconnuDonneErreurAdminApi() {
        server.expect(requestTo(ROLES_URL + "/INCONNU")).andRespond(withStatus(HttpStatus.NOT_FOUND));

        assertThatThrownBy(() -> client.assignerRoleAUtilisateur("kc-123", "INCONNU", "admin-token"))
                .isInstanceOf(ErreurAdminApiKeycloakException.class)
                .hasMessageContaining("INCONNU");
    }

    // ----- Outils -----

    private static org.springframework.test.web.client.ResponseCreator tokenJson(String token, long expiresIn) {
        return withSuccess("{\"access_token\":\"" + token + "\",\"expires_in\":" + expiresIn + "}", MediaType.APPLICATION_JSON);
    }

    private static UserRequestDto inscription() {
        return new UserRequestDto("Awa", "Diop", "awa@gmail.com", "77 123 45 67", "Secret@123", "Secret@123", UtilisateurRole.USER);
    }

    private static ApplicationProperties properties() {
        ApplicationProperties p = new ApplicationProperties();
        p.setKcurl(TOKEN_URL);
        p.setLogoutUrl(LOGOUT_URL);
        p.setCreateUser(USERS_URL);
        p.setRolesUrl(ROLES_URL);
        p.setClientId("user-service-admin");
        p.setClientSecret("admin-secret");
        p.setLoginClientId("eventhub-gateway");
        p.setLoginClientSecret("gateway-secret");
        return p;
    }
}
