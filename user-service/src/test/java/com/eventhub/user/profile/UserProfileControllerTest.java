package com.eventhub.user.profile;

import com.eventhub.user.config.SecurityConfig;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.BDDMockito.given;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.jwt;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Test "slice" de la couche web : seuls le contrôleur, la sécurité et le gestionnaire d'erreurs
 * sont chargés. Le service est remplacé par un mock -> pas de base de données, pas de Docker.
 * jwt() simule un token déjà validé : on teste nos règles d'accès sans Keycloak.
 */
@WebMvcTest(UserProfileController.class)
@Import(SecurityConfig.class)
class UserProfileControllerTest {

    private static final UUID ALICE_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");

    @Autowired
    MockMvc mvc;

    @MockitoBean
    UserProfileService service;

    // Évite que Spring tente de contacter Keycloak pour construire le vrai décodeur
    @MockitoBean
    JwtDecoder jwtDecoder;

    @Test
    void meSansTokenRenvoie401() throws Exception {
        mvc.perform(get("/api/users/me"))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void meRenvoieLeProfilDeLUtilisateurConnecte() throws Exception {
        given(service.getOrCreateCurrent(any())).willReturn(alice());

        mvc.perform(get("/api/users/me").with(jwt().jwt(j -> j.subject(ALICE_ID.toString()))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.id").value(ALICE_ID.toString()))
                .andExpect(jsonPath("$.username").value("alice"))
                .andExpect(jsonPath("$.version").doesNotExist());
    }

    @Test
    void updateMeAvecTelephoneInvalideRenvoie400() throws Exception {
        mvc.perform(put("/api/users/me").with(jwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"phoneNumber": "pas-un-numero", "city": "Lyon"}
                                """))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(service);
    }

    @Test
    void updateMeTransmetLesCoordonneesAuService() throws Exception {
        given(service.updateCurrentContact(any(), eq("+33 6 12 34 56 78"), eq("Lyon"))).willReturn(alice());

        mvc.perform(put("/api/users/me").with(jwt())
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"phoneNumber": "+33 6 12 34 56 78", "city": "Lyon"}
                                """))
                .andExpect(status().isOk());
    }

    @Test
    void byIdEstInterditAUnSimpleUtilisateur() throws Exception {
        mvc.perform(get("/api/users/{id}", ALICE_ID)
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_USER"))))
                .andExpect(status().isForbidden());
    }

    @Test
    void byIdEstAutoriseAUnAdmin() throws Exception {
        given(service.getById(ALICE_ID)).willReturn(alice());

        mvc.perform(get("/api/users/{id}", ALICE_ID)
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.username").value("alice"));
    }

    @Test
    void byIdInconnuRenvoie404() throws Exception {
        UUID unknown = UUID.randomUUID();
        given(service.getById(unknown)).willThrow(new UserProfileNotFoundException(unknown));

        mvc.perform(get("/api/users/{id}", unknown)
                        .with(jwt().authorities(new SimpleGrantedAuthority("ROLE_ADMIN"))))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.status").value(404));
    }

    private static UserProfile alice() {
        UserProfile profile = UserProfile.create(ALICE_ID, "alice");
        profile.syncIdentity("alice", "alice@eventhub.local", "Alice", "User");
        return profile;
    }
}
