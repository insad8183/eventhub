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
import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.springframework.stereotype.Service;
import org.springframework.web.client.ResourceAccessException;

import java.time.Duration;
import java.time.Instant;
import java.util.Objects;
import java.util.Optional;

/**
 * Logique métier des utilisateurs.
 * <p>
 * Un utilisateur existe dans DEUX systèmes : Keycloak (compte, mot de passe, rôles) et notre base
 * (profil). Ils ne partagent pas de transaction : impossible de faire un seul "commit" pour les deux.
 * Si une étape échoue après la création dans Keycloak, on annule à la main en supprimant le compte
 * Keycloak : c'est le principe de la <b>compensation</b> (rollback manuel).
 */
@Slf4j
@Service
@RequiredArgsConstructor
public class UserService {

    /**
     * Tolérance sur les horloges pour reconnaître "notre" compte orphelin : un compte trouvé par email
     * n'est supprimé que s'il a été créé au plus tôt 5 s avant notre tentative.
     */
    private static final Duration TOLERANCE_HORLOGE = Duration.ofSeconds(5);

    /**
     * Quand la réponse de Keycloak n'est jamais arrivée (délai dépassé), Keycloak est peut-être ENCORE
     * en train de créer le compte : une seule recherche immédiate risquerait de ne rien trouver.
     * On cherche donc plusieurs fois, avec une pause entre chaque essai (3 essais, environ 6 s au plus).
     */
    private static final int NOMBRE_RECHERCHES_ORPHELIN = 3;

    private final UserRepository userRepository;
    private final KeycloakClient keycloakClient;
    private final UserMapper userMapper;

    /** Pause entre deux recherches du compte orphelin. Pas "final" : les tests la mettent à zéro. */
    private Duration pauseEntreRecherches = Duration.ofSeconds(3);

    /**
     * Inscription d'un nouvel utilisateur.
     * <ol>
     *   <li>Vérifications locales (mots de passe identiques, email libre, rôle autorisé) AVANT tout appel à Keycloak ;</li>
     *   <li>création du compte dans Keycloak -> on récupère son keycloakId ;</li>
     *   <li>attribution du rôle choisi (utilisateurRole du DTO) puis enregistrement du profil en base.</li>
     * </ol>
     * Si l'étape 3 échoue, le compte Keycloak est supprimé (rollback). Comme la base n'est écrite
     * qu'APRÈS Keycloak, le cas "présent en base mais absent de Keycloak" ne peut pas se produire.
     * <p>
     * Cas particulier de l'étape 2 : si Keycloak répond trop tard (délai dépassé), il a pu créer le compte
     * sans qu'on reçoive son id. On le recherche alors par email pour le supprimer (voir nettoyerCompteOrphelin).
     * <p>
     * Pas de @Transactional ici : on ne garde pas une connexion à la base ouverte pendant les appels
     * réseau à Keycloak. saveAndFlush a sa propre transaction (celle du repository).
     *
     * @throws PasswordMismatchException       mots de passe différents (400)
     * @throws EmailDejaUtiliseException       email déjà pris, chez nous ou dans Keycloak (409)
     * @throws MotDePasseRefuseException       mot de passe refusé par Keycloak (400)
     * @throws ErreurAdminApiKeycloakException Keycloak en erreur (503)
     */
    public UserResponseDto inscription(UserRequestDto dto) {
        // 1. Vérifications peu coûteuses, sans appeler Keycloak
        verifierMotsDePasseIdentiques(dto.password(), dto.confirmPassword());
        verifierEmailDisponible(dto.email());
        verifierRoleAutorise(dto.utilisateurRole());

        // 2. Création du compte dans Keycloak
        String tokenAdmin = keycloakClient.obtenirTokenAdmin();
        Instant debutCreation = Instant.now();
        String keycloakId;
        try {
            keycloakId = keycloakClient.creerUtilisateur(dto, tokenAdmin);
        } catch (ErreurAdminApiKeycloakException e) {
            // Erreur technique (ex. délai dépassé) : le compte a peut-être été créé quand même
            nettoyerCompteOrphelin(dto.email(), debutCreation, tokenAdmin, e);
            throw e;
        }

        // 3. Rôle + enregistrement en base ; en cas d'échec, on supprime le compte Keycloak
        User utilisateur;
        try {
            // name() = nom exact du rôle dans le realm Keycloak (USER, ORGANIZER)
            keycloakClient.assignerRoleAUtilisateur(keycloakId, dto.utilisateurRole().name(), tokenAdmin);
            // saveAndFlush (et pas save) : l'INSERT part tout de suite, donc une violation de contrainte
            // (ex. même email inséré entre-temps par une autre requête) est levée ICI, dans le try
            utilisateur = userRepository.saveAndFlush(User.register(
                    keycloakId, dto.firstName(), dto.lastName(), dto.email(), dto.phone()));
        } catch (RuntimeException e) {
            annulerCreationKeycloak(keycloakId, tokenAdmin, e);
            throw e; // l'erreur d'origine remonte au client (via GlobalExceptionHandler)
        }

        log.info("Utilisateur inscrit : id={}, keycloakId={}", utilisateur.getId(), keycloakId);
        return userMapper.toResponse(utilisateur);
    }

    /**
     * Connexion d'un utilisateur, vérifiée des DEUX côtés :
     * <ol>
     *   <li>Keycloak vérifie l'email et le mot de passe et fournit les tokens ;</li>
     *   <li>notre base doit contenir le profil de cet utilisateur.</li>
     * </ol>
     * Keycloak d'abord, volontairement : si on vérifiait la base en premier, quelqu'un pourrait tester
     * des emails SANS mot de passe et découvrir lesquels sont inscrits. Ici, seul celui qui connaît
     * le bon mot de passe atteint l'étape 2.
     *
     * @throws IdentifiantsInvalidesException  email ou mot de passe incorrect (401)
     * @throws ProfilIntrouvableException      compte Keycloak sans profil en base (403)
     * @throws ErreurAdminApiKeycloakException Keycloak en erreur (503)
     */
    public OAuthIdpTokenResponseDTO connexion(ConnexionRequestDto dto) {
        OAuthIdpTokenResponseDTO tokens = keycloakClient.connexion(dto.email(), dto.password());
        try {
            verifierProfilExiste(dto.email());
        } catch (RuntimeException e) {
            // À ce stade Keycloak a déjà ouvert une session. Quelle que soit l'erreur (profil absent,
            // base de données en panne...), on ne rendra pas les tokens au client : on ferme donc
            // la session tout de suite, pour ne pas la laisser active jusqu'à son expiration.
            fermerSession(tokens);
            throw e;
        }
        log.info("Connexion réussie");
        return tokens;
    }

    /**
     * Le profil doit exister dans notre base (cas contraire : alice, bob, carol créés directement
     * dans le realm Keycloak, sans passer par l'inscription).
     */
    private void verifierProfilExiste(String email) {
        if (!userRepository.existsByEmail(email)) {
            log.warn("Connexion refusée : compte Keycloak sans profil dans users_db");
            throw new ProfilIntrouvableException();
        }
    }

    /** Ferme la session Keycloak de ces tokens (sans erreur si la déconnexion échoue : voir KeycloakClient). */
    private void fermerSession(OAuthIdpTokenResponseDTO tokens) {
        if (tokens.getRefreshToken() != null) {
            keycloakClient.deconnexion(tokens.getRefreshToken());
        }
    }

    /**
     * Le mot de passe et sa confirmation doivent être identiques.
     * Objects.equals gère aussi null sans NullPointerException.
     */
    private void verifierMotsDePasseIdentiques(String motDePasse, String confirmation) {
        if (!Objects.equals(motDePasse, confirmation)) {
            throw new PasswordMismatchException();
        }
    }

    /**
     * L'email ne doit pas déjà exister dans notre base. Vérifié avant Keycloak pour éviter
     * de créer un compte Keycloak qu'il faudrait aussitôt supprimer.
     */
    private void verifierEmailDisponible(String email) {
        if (userRepository.existsByEmail(email)) {
            throw new EmailDejaUtiliseException(email);
        }
    }

    /**
     * Le rôle choisi doit être autorisé à l'inscription : USER ou ORGANIZER, jamais ADMIN.
     * L'inscription est une route PUBLIQUE : sans cette vérification, n'importe qui pourrait
     * envoyer "utilisateurRole": "ADMIN" et obtenir tous les droits (élévation de privilèges).
     */
    private void verifierRoleAutorise(UtilisateurRole role) {
        if (!role.estAutoriseALInscription()) {
            throw new InvalidUserDataException("le rôle " + role + " ne peut pas être choisi à l'inscription");
        }
    }

    /**
     * La création a échoué sur une erreur technique, mais Keycloak a peut-être créé le compte quand même
     * (réponse arrivée après notre délai). On le cherche par email et on le supprime s'il existe.
     * <p>
     * Combien de recherches ?
     * <ul>
     *   <li>Réponse jamais reçue (délai dépassé, cause ResourceAccessException) : Keycloak traite peut-être
     *       ENCORE la création. On cherche jusqu'à {@value #NOMBRE_RECHERCHES_ORPHELIN} fois, avec une pause
     *       entre chaque essai, et on s'arrête dès que le compte est trouvé et supprimé.</li>
     *   <li>Keycloak a répondu une erreur (ex. 500) : sa réponse est définitive, une seule recherche suffit.</li>
     * </ul>
     * Sécurité : on ne supprime que si le compte a été créé PENDANT notre tentative (date de création
     * >= début - tolérance). Un compte plus ancien avec cet email (ex. alice, créée directement dans le
     * realm) n'est pas le nôtre : on ne doit surtout pas le supprimer.
     * <p>
     * Si la recherche ou la suppression échoue (Keycloak toujours injoignable), on log en ERROR pour un
     * nettoyage manuel et on attache l'échec à l'erreur d'origine sans la masquer.
     */
    private void nettoyerCompteOrphelin(String email, Instant debutCreation, String tokenAdmin, RuntimeException cause) {
        boolean reponseJamaisRecue = cause.getCause() instanceof ResourceAccessException;
        int nombreRecherches = reponseJamaisRecue ? NOMBRE_RECHERCHES_ORPHELIN : 1;
        try {
            for (int essai = 1; essai <= nombreRecherches; essai++) {
                if (essai > 1 && !attendre(pauseEntreRecherches)) {
                    return; // thread interrompu (arrêt de l'application) : on abandonne la recherche
                }
                Optional<KeycloakClient.CompteKeycloak> orphelin = keycloakClient
                        .rechercherUtilisateurParEmail(email, tokenAdmin)
                        .filter(compte -> compte.creeLe() != null
                                && !compte.creeLe().isBefore(debutCreation.minus(TOLERANCE_HORLOGE)));
                if (orphelin.isPresent()) {
                    log.warn("Compte Keycloak créé malgré l'erreur (essai {}), suppression : keycloakId={}",
                            essai, orphelin.get().id());
                    keycloakClient.supprimerUtilisateur(orphelin.get().id(), tokenAdmin);
                    return;
                }
            }
        } catch (RuntimeException echecNettoyage) {
            log.error("NETTOYAGE IMPOSSIBLE : un compte Keycloak orphelin existe peut-être pour cette inscription",
                    echecNettoyage);
            cause.addSuppressed(echecNettoyage);
        }
    }

    /**
     * Met le thread en pause. Si le thread est interrompu (ex. arrêt de l'application), on remet le
     * drapeau d'interruption (bonne pratique : ne jamais "avaler" une interruption) et on retourne false.
     */
    private static boolean attendre(Duration duree) {
        try {
            Thread.sleep(duree);
            return true;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            return false;
        }
    }

    /**
     * Rollback : supprime le compte Keycloak créé à l'étape 2.
     * Si cette suppression échoue aussi (Keycloak tombé entre-temps), on log en ERROR avec le keycloakId
     * pour un nettoyage manuel, et on attache cet échec à l'erreur d'origine (addSuppressed) sans la masquer.
     */
    private void annulerCreationKeycloak(String keycloakId, String tokenAdmin, RuntimeException cause) {
        log.warn("Échec de l'inscription après création dans Keycloak, rollback : keycloakId={}", keycloakId);
        try {
            keycloakClient.supprimerUtilisateur(keycloakId, tokenAdmin);
        } catch (RuntimeException echecRollback) {
            log.error("ROLLBACK IMPOSSIBLE : compte Keycloak orphelin à supprimer à la main, keycloakId={}",
                    keycloakId, echecRollback);
            cause.addSuppressed(echecRollback);
        }
    }
}
