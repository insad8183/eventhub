package com.eventhub.user.controller;

import com.eventhub.user.config.SecurityConfig;
import com.eventhub.user.service.IdentifiantsInvalidesException;
import com.eventhub.user.service.UserService;
import com.eventhub.user.service.dto.ConnexionRequestDto;
import com.eventhub.user.service.dto.OAuthIdpTokenResponseDTO;
import com.eventhub.user.service.dto.UserRequestDto;
import com.eventhub.user.service.dto.UserResponseDto;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.webmvc.test.autoconfigure.WebMvcTest;
import org.springframework.context.annotation.Import;
import org.springframework.http.MediaType;
import org.springframework.security.oauth2.jwt.JwtDecoder;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.util.ReflectionTestUtils;
import org.springframework.test.web.servlet.MockMvc;

import java.time.Instant;
import java.util.UUID;

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * Test "slice" web : seuls le contrôleur, GlobalExceptionHandler et la sécurité sont chargés ;
 * UserService est un mock. On vérifie les routes, les codes HTTP, la validation et que
 * l'inscription et la connexion sont accessibles SANS token.
 */
@WebMvcTest(UserController.class)
@Import(SecurityConfig.class)
class UserControllerTest {

    private static final String INSCRIPTION_JSON = """
            {"firstName":"Awa","lastName":"Diop","email":"awa@gmail.com","phone":"77 123 45 67",
             "password":"Secret@123","confirmPassword":"Secret@123"}""";

    @Autowired
    MockMvc mockMvc;

    @MockitoBean
    UserService userService;

    // Remplace le décodeur JWT réel, qui contacterait Keycloak
    @MockitoBean
    JwtDecoder jwtDecoder;

    @Test
    void inscriptionSansTokenRepond201AvecLeProfil() throws Exception {
        when(userService.inscription(any(UserRequestDto.class))).thenReturn(new UserResponseDto(
                UUID.randomUUID(), "kc-1", "Awa", "Diop", "awa@gmail.com", "+221771234567", Instant.now()));

        mockMvc.perform(post("/api/users/inscription").contentType(MediaType.APPLICATION_JSON).content(INSCRIPTION_JSON))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.keycloakId").value("kc-1"))
                .andExpect(jsonPath("$.email").value("awa@gmail.com"));
    }

    @Test
    void uneInscriptionInvalideEstRefuseeEn400SansAppelerLeService() throws Exception {
        mockMvc.perform(post("/api/users/inscription").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"firstName\":\"\",\"email\":\"pas-un-email\"}"))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(userService);
    }

    @Test
    void unRoleInconnuDansLeJsonEstRefuseEn400() throws Exception {
        mockMvc.perform(post("/api/users/inscription").contentType(MediaType.APPLICATION_JSON)
                        .content(INSCRIPTION_JSON.replace("}", ",\"utilisateurRole\":\"SUPER\"}")))
                .andExpect(status().isBadRequest());

        verifyNoInteractions(userService);
    }

    @Test
    void connexionSansTokenRepond200AvecLesTokens() throws Exception {
        OAuthIdpTokenResponseDTO tokens = new OAuthIdpTokenResponseDTO();
        ReflectionTestUtils.setField(tokens, "accessToken", "user-token");
        ReflectionTestUtils.setField(tokens, "expiresIn", 900L);
        when(userService.connexion(any(ConnexionRequestDto.class))).thenReturn(tokens);

        mockMvc.perform(post("/api/users/connexion").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"awa@gmail.com\",\"password\":\"Secret@123\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.access_token").value("user-token"))
                .andExpect(jsonPath("$.expires_in").value(900));
    }

    @Test
    void desIdentifiantsInvalidesDonnent401() throws Exception {
        when(userService.connexion(any(ConnexionRequestDto.class))).thenThrow(new IdentifiantsInvalidesException());

        mockMvc.perform(post("/api/users/connexion").contentType(MediaType.APPLICATION_JSON)
                        .content("{\"email\":\"awa@gmail.com\",\"password\":\"Faux@1234\"}"))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.detail").value("email ou mot de passe incorrect"));
    }

    @Test
    void lesAutresRoutesExigentToujoursUnToken() throws Exception {
        mockMvc.perform(get("/api/users/quelque-chose"))
                .andExpect(status().isUnauthorized());
    }
}
