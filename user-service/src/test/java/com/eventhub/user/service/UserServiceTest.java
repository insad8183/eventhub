package com.eventhub.user.service;

import com.eventhub.user.domain.InvalidUserDataException;
import com.eventhub.user.domain.User;
import com.eventhub.user.domain.UtilisateurRole;
import com.eventhub.user.repository.UserRepository;
import com.eventhub.user.service.dto.ConnexionRequestDto;
import com.eventhub.user.service.dto.OAuthIdpTokenResponseDTO;
import com.eventhub.user.service.dto.UserRequestDto;
import com.eventhub.user.service.dto.UserResponseDto;
import com.eventhub.user.service.mapper.UserMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.DataAccessResourceFailureException;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.test.util.ReflectionTestUtils;

import java.time.Duration;
import java.time.Instant;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.AdditionalAnswers.returnsFirstArg;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.times;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * Test unitaire de UserService : Keycloak, la base et le mapper sont remplacés par des mocks Mockito.
 * On vérifie surtout le ROLLBACK de l'inscription et la double vérification de la connexion.
 */
@ExtendWith(MockitoExtension.class)
class UserServiceTest {

    @Mock
    UserRepository userRepository;
    @Mock
    KeycloakClient keycloakClient;
    @Mock
    UserMapper userMapper;

    @InjectMocks
    UserService userService;

    @BeforeEach
    void pasDeVraiePause() {
        // Les recherches répétées du compte orphelin attendent 3 s entre deux essais : inutile dans un test
        ReflectionTestUtils.setField(userService, "pauseEntreRecherches", Duration.ZERO);
    }

    @Test
    void reponseJamaisRecueLeCompteCreeEnRetardEstTrouveAuDeuxiemeEssai() {
        when(keycloakClient.obtenirTokenAdmin()).thenReturn("admin-token");
        ErreurAdminApiKeycloakException delaiDepasse = new ErreurAdminApiKeycloakException(
                "Keycloak injoignable", new ResourceAccessException("Read timed out"));
        when(keycloakClient.creerUtilisateur(any(), anyString())).thenThrow(delaiDepasse);
        // 1er essai : Keycloak n'a pas encore fini de créer le compte ; 2e essai : il existe
        when(keycloakClient.rechercherUtilisateurParEmail("awa@gmail.com", "admin-token"))
                .thenReturn(Optional.empty())
                .thenReturn(Optional.of(new KeycloakClient.CompteKeycloak("kc-tardif", Instant.now())));

        assertThatThrownBy(() -> userService.inscription(inscription("Secret@123", "Secret@123")))
                .isSameAs(delaiDepasse);

        verify(keycloakClient, times(2)).rechercherUtilisateurParEmail("awa@gmail.com", "admin-token");
        verify(keycloakClient).supprimerUtilisateur("kc-tardif", "admin-token");
    }

    @Test
    void reponseJamaisRecueSansCompteTrouveOnChercheTroisFoisPuisOnAbandonne() {
        when(keycloakClient.obtenirTokenAdmin()).thenReturn("admin-token");
        when(keycloakClient.creerUtilisateur(any(), anyString())).thenThrow(new ErreurAdminApiKeycloakException(
                "Keycloak injoignable", new ResourceAccessException("Read timed out")));
        when(keycloakClient.rechercherUtilisateurParEmail("awa@gmail.com", "admin-token")).thenReturn(Optional.empty());

        assertThatThrownBy(() -> userService.inscription(inscription("Secret@123", "Secret@123")))
                .isInstanceOf(ErreurAdminApiKeycloakException.class);

        verify(keycloakClient, times(3)).rechercherUtilisateurParEmail("awa@gmail.com", "admin-token");
        verify(keycloakClient, never()).supprimerUtilisateur(anyString(), anyString());
    }

    @Test
    void siKeycloakARepondUneErreurUneSeuleRechercheSuffit() {
        when(keycloakClient.obtenirTokenAdmin()).thenReturn("admin-token");
        // Erreur 500 : Keycloak a répondu, sa réponse est définitive (pas de ResourceAccessException)
        when(keycloakClient.creerUtilisateur(any(), anyString()))
                .thenThrow(new ErreurAdminApiKeycloakException("Échec de la création (HTTP 500)"));

        assertThatThrownBy(() -> userService.inscription(inscription("Secret@123", "Secret@123")))
                .isInstanceOf(ErreurAdminApiKeycloakException.class);

        verify(keycloakClient, times(1)).rechercherUtilisateurParEmail("awa@gmail.com", "admin-token");
    }

    @Test
    void siLaBaseEstEnPanneALaConnexionLaSessionKeycloakEstFermee() {
        when(keycloakClient.connexion("awa@gmail.com", "Secret@123")).thenReturn(tokens("refresh"));
        DataAccessResourceFailureException basePanne = new DataAccessResourceFailureException("users-db injoignable");
        when(userRepository.existsByEmail("awa@gmail.com")).thenThrow(basePanne);

        assertThatThrownBy(() -> userService.connexion(new ConnexionRequestDto("awa@gmail.com", "Secret@123")))
                .isSameAs(basePanne);

        verify(keycloakClient).deconnexion("refresh");
    }

    // ----- Inscription -----

    @Test
    void inscriptionReussieCreeLeCompteDonneLeRoleEtEnregistreEnBase() {
        UserRequestDto dto = inscription("Secret@123", "Secret@123");
        when(keycloakClient.obtenirTokenAdmin()).thenReturn("admin-token");
        when(keycloakClient.creerUtilisateur(dto, "admin-token")).thenReturn("kc-1");
        when(userRepository.saveAndFlush(any(User.class))).then(returnsFirstArg());
        UserResponseDto attendu = new UserResponseDto(UUID.randomUUID(), "kc-1", "Awa", "Diop",
                "awa@gmail.com", "+221771234567", Instant.now());
        when(userMapper.toResponse(any(User.class))).thenReturn(attendu);

        assertThat(userService.inscription(dto)).isEqualTo(attendu);

        verify(keycloakClient).assignerRoleAUtilisateur("kc-1", "USER", "admin-token");
        verify(keycloakClient, never()).supprimerUtilisateur(anyString(), anyString());
    }

    @Test
    void unOrganisateurRecoitLeRoleOrganizer() {
        UserRequestDto dto = inscription("Secret@123", "Secret@123", UtilisateurRole.ORGANIZER);
        when(keycloakClient.obtenirTokenAdmin()).thenReturn("admin-token");
        when(keycloakClient.creerUtilisateur(dto, "admin-token")).thenReturn("kc-1");
        when(userRepository.saveAndFlush(any(User.class))).then(returnsFirstArg());

        userService.inscription(dto);

        verify(keycloakClient).assignerRoleAUtilisateur("kc-1", "ORGANIZER", "admin-token");
    }

    @Test
    void leRoleAdminEstRefuseALInscriptionSansToucherAKeycloak() {
        assertThatThrownBy(() -> userService.inscription(inscription("Secret@123", "Secret@123", UtilisateurRole.ADMIN)))
                .isInstanceOf(InvalidUserDataException.class)
                .hasMessageContaining("ADMIN");

        verifyNoInteractions(keycloakClient);
    }

    @Test
    void siLaCreationDepasseLeDelaiLeCompteCreeQuandMemeEstSupprime() {
        when(keycloakClient.obtenirTokenAdmin()).thenReturn("admin-token");
        ErreurAdminApiKeycloakException delaiDepasse = new ErreurAdminApiKeycloakException("Keycloak injoignable");
        when(keycloakClient.creerUtilisateur(any(), anyString())).thenThrow(delaiDepasse);
        // Keycloak a créé le compte malgré tout, juste maintenant
        when(keycloakClient.rechercherUtilisateurParEmail("awa@gmail.com", "admin-token"))
                .thenReturn(Optional.of(new KeycloakClient.CompteKeycloak("kc-orphelin", Instant.now())));

        assertThatThrownBy(() -> userService.inscription(inscription("Secret@123", "Secret@123")))
                .isSameAs(delaiDepasse);

        verify(keycloakClient).supprimerUtilisateur("kc-orphelin", "admin-token");
        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void unCompteAncienAvecLeMemeEmailNEstJamaisSupprime() {
        when(keycloakClient.obtenirTokenAdmin()).thenReturn("admin-token");
        when(keycloakClient.creerUtilisateur(any(), anyString()))
                .thenThrow(new ErreurAdminApiKeycloakException("Keycloak injoignable"));
        // Compte créé il y a une heure (ex. alice, créée dans le realm) : ce n'est pas le nôtre
        when(keycloakClient.rechercherUtilisateurParEmail("awa@gmail.com", "admin-token"))
                .thenReturn(Optional.of(new KeycloakClient.CompteKeycloak("kc-ancien", Instant.now().minusSeconds(3600))));

        assertThatThrownBy(() -> userService.inscription(inscription("Secret@123", "Secret@123")))
                .isInstanceOf(ErreurAdminApiKeycloakException.class);

        verify(keycloakClient, never()).supprimerUtilisateur(anyString(), anyString());
    }

    @Test
    void desMotsDePasseDifferentsSontRefusesSansToucherAKeycloakNiALaBase() {
        assertThatThrownBy(() -> userService.inscription(inscription("Secret@123", "Autre@1234")))
                .isInstanceOf(PasswordMismatchException.class);

        verifyNoInteractions(keycloakClient, userRepository);
    }

    @Test
    void unEmailDejaEnBaseEstRefuseSansCreerDeCompteKeycloak() {
        when(userRepository.existsByEmail("awa@gmail.com")).thenReturn(true);

        assertThatThrownBy(() -> userService.inscription(inscription("Secret@123", "Secret@123")))
                .isInstanceOf(EmailDejaUtiliseException.class);

        verifyNoInteractions(keycloakClient);
    }

    @Test
    void siLaCreationKeycloakEchoueRienNEstEnregistreNiAnnule() {
        when(keycloakClient.obtenirTokenAdmin()).thenReturn("admin-token");
        when(keycloakClient.creerUtilisateur(any(), anyString()))
                .thenThrow(new ErreurAdminApiKeycloakException("Keycloak arrêté"));

        assertThatThrownBy(() -> userService.inscription(inscription("Secret@123", "Secret@123")))
                .isInstanceOf(ErreurAdminApiKeycloakException.class);

        verify(userRepository, never()).saveAndFlush(any());
        verify(keycloakClient, never()).supprimerUtilisateur(anyString(), anyString());
    }

    @Test
    void siLaBaseEchoueLeCompteKeycloakEstSupprime() {
        when(keycloakClient.obtenirTokenAdmin()).thenReturn("admin-token");
        when(keycloakClient.creerUtilisateur(any(), anyString())).thenReturn("kc-1");
        DataIntegrityViolationException erreurBase = new DataIntegrityViolationException("uk_users_email");
        when(userRepository.saveAndFlush(any(User.class))).thenThrow(erreurBase);

        assertThatThrownBy(() -> userService.inscription(inscription("Secret@123", "Secret@123")))
                .isSameAs(erreurBase); // l'erreur d'origine remonte (-> 409)

        verify(keycloakClient).supprimerUtilisateur("kc-1", "admin-token");
    }

    @Test
    void siLAssignationDuRoleEchoueLeCompteEstSupprimeEtRienNEstEnregistre() {
        when(keycloakClient.obtenirTokenAdmin()).thenReturn("admin-token");
        when(keycloakClient.creerUtilisateur(any(), anyString())).thenReturn("kc-1");
        doThrow(new ErreurAdminApiKeycloakException("rôle"))
                .when(keycloakClient).assignerRoleAUtilisateur("kc-1", "USER", "admin-token");

        assertThatThrownBy(() -> userService.inscription(inscription("Secret@123", "Secret@123")))
                .isInstanceOf(ErreurAdminApiKeycloakException.class);

        verify(keycloakClient).supprimerUtilisateur("kc-1", "admin-token");
        verify(userRepository, never()).saveAndFlush(any());
    }

    @Test
    void siLeRollbackEchoueAussiLErreurDOrigineRemonteAvecLEchecAttache() {
        when(keycloakClient.obtenirTokenAdmin()).thenReturn("admin-token");
        when(keycloakClient.creerUtilisateur(any(), anyString())).thenReturn("kc-1");
        DataIntegrityViolationException erreurBase = new DataIntegrityViolationException("base");
        when(userRepository.saveAndFlush(any(User.class))).thenThrow(erreurBase);
        ErreurAdminApiKeycloakException echecRollback = new ErreurAdminApiKeycloakException("Keycloak tombé");
        doThrow(echecRollback).when(keycloakClient).supprimerUtilisateur("kc-1", "admin-token");

        assertThatThrownBy(() -> userService.inscription(inscription("Secret@123", "Secret@123")))
                .isSameAs(erreurBase)
                .satisfies(e -> assertThat(e.getSuppressed()).containsExactly(echecRollback));
    }

    // ----- Connexion -----

    @Test
    void connexionReussieRenvoieLesTokens() {
        OAuthIdpTokenResponseDTO tokens = tokens("refresh");
        when(keycloakClient.connexion("awa@gmail.com", "Secret@123")).thenReturn(tokens);
        when(userRepository.existsByEmail("awa@gmail.com")).thenReturn(true);

        assertThat(userService.connexion(new ConnexionRequestDto("Awa@Gmail.com", "Secret@123"))).isSameAs(tokens);

        verify(keycloakClient, never()).deconnexion(anyString());
    }

    @Test
    void sansProfilEnBaseLaConnexionEstRefuseeEtLaSessionKeycloakFermee() {
        when(keycloakClient.connexion("alice@eventhub.local", "password")).thenReturn(tokens("refresh"));
        when(userRepository.existsByEmail("alice@eventhub.local")).thenReturn(false);

        assertThatThrownBy(() -> userService.connexion(new ConnexionRequestDto("alice@eventhub.local", "password")))
                .isInstanceOf(ProfilIntrouvableException.class);

        verify(keycloakClient).deconnexion("refresh");
    }

    @Test
    void desIdentifiantsInvalidesNeVerifientPasLaBase() {
        when(keycloakClient.connexion(anyString(), anyString())).thenThrow(new IdentifiantsInvalidesException());

        assertThatThrownBy(() -> userService.connexion(new ConnexionRequestDto("awa@gmail.com", "Faux@1234")))
                .isInstanceOf(IdentifiantsInvalidesException.class);

        verifyNoInteractions(userRepository);
    }

    // ----- Outils -----

    private static UserRequestDto inscription(String password, String confirmPassword) {
        return inscription(password, confirmPassword, UtilisateurRole.USER);
    }

    private static UserRequestDto inscription(String password, String confirmPassword, UtilisateurRole role) {
        return new UserRequestDto("Awa", "Diop", "awa@gmail.com", "77 123 45 67", password, confirmPassword, role);
    }

    /** Le DTO n'a pas de setter (il est rempli par Jackson) : on remplit ses champs par réflexion. */
    private static OAuthIdpTokenResponseDTO tokens(String refreshToken) {
        OAuthIdpTokenResponseDTO tokens = new OAuthIdpTokenResponseDTO();
        ReflectionTestUtils.setField(tokens, "accessToken", "user-token");
        ReflectionTestUtils.setField(tokens, "refreshToken", refreshToken);
        return tokens;
    }
}
