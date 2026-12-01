package com.eventhub.user.profile;

import com.eventhub.user.TestcontainersConfiguration;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.JwtRequestPostProcessor;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Test d'intégration de bout en bout dans le service : HTTP -> contrôleur -> service -> JPA -> vrai PostgreSQL
 * (lancé par Testcontainers). Vérifie aussi que la migration Flyway correspond bien à l'entité
 * (ddl-auto=validate ferait échouer le démarrage sinon).
 */
@SpringBootTest
@AutoConfigureMockMvc
@Import(TestcontainersConfiguration.class)
class UserProfileIntegrationTest {

    @Autowired
    MockMvc mvc;

    @Autowired
    UserProfileRepository repository;

    @Test
    void premiereConnexionCreeLeProfilPuisLesCoordonneesSontEnregistrees() throws Exception {
        UUID id = UUID.randomUUID();
        String username = "user-" + id.toString().substring(0, 8);

        // 1. Premier GET /me : le profil est créé à partir des claims du JWT
        mvc.perform(get("/api/users/me").with(keycloakJwt(id, username, "Dupont")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value(username))
                .andExpect(jsonPath("$.lastName").value("Dupont"))
                .andExpect(jsonPath("$.phoneNumber").doesNotExist());
        assertThat(repository.findById(id)).isPresent();

        // 2. PUT /me : les coordonnées sont persistées
        mvc.perform(put("/api/users/me").with(keycloakJwt(id, username, "Dupont"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"phoneNumber": "0612345678", "city": "Lyon"}
                                """))
                .andExpect(status().isOk());

        // 3. Le nom a changé dans Keycloak : il est resynchronisé, les coordonnées sont conservées
        mvc.perform(get("/api/users/me").with(keycloakJwt(id, username, "Martin")))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.lastName").value("Martin"))
                .andExpect(jsonPath("$.city").value("Lyon"));

        assertThat(repository.count()).isGreaterThanOrEqualTo(1);
        assertThat(repository.findById(id)).get()
                .satisfies(p -> {
                    assertThat(p.getPhoneNumber()).isEqualTo("0612345678");
                    assertThat(p.getLastName()).isEqualTo("Martin");
                });
    }

    /** Un JWT qui ressemble à ceux de Keycloak (mêmes noms de claims). */
    private static JwtRequestPostProcessor keycloakJwt(UUID id, String username, String lastName) {
        return jwt().jwt(j -> j
                .subject(id.toString())
                .claim("preferred_username", username)
                .claim("email", username + "@eventhub.local")
                .claim("given_name", "Test")
                .claim("family_name", lastName));
    }
}
