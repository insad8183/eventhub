package com.eventhub.user.profile;

import lombok.RequiredArgsConstructor;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.UUID;

/**
 * Logique métier des profils. Le service reçoit le JWT déjà vérifié par Spring Security :
 * il n'a qu'à en lire les claims standard d'OpenID Connect.
 */
@Service
@RequiredArgsConstructor // Lombok : constructeur pour les champs final -> injection par constructeur
public class UserProfileService {

    private final UserProfileRepository repository;

    /**
     * Renvoie le profil de l'utilisateur connecté et le crée s'il n'existe pas encore
     * (création "à la première connexion"). L'identité est resynchronisée depuis Keycloak à chaque appel.
     * <p>
     * Limite connue : deux tout premiers appels simultanés peuvent tenter deux INSERT ;
     * le second échoue sur la clé primaire. Acceptable pour l'instant : l'étape "inscription"
     * créera le profil en amont.
     */
    @Transactional
    public UserProfile getOrCreateCurrent(Jwt jwt) {
        UUID id = UUID.fromString(jwt.getSubject());
        String username = jwt.getClaimAsString("preferred_username");

        UserProfile profile = repository.findById(id)
                .orElseGet(() -> repository.save(UserProfile.create(id, username)));

        profile.syncIdentity(
                username,
                jwt.getClaimAsString("email"),
                jwt.getClaimAsString("given_name"),
                jwt.getClaimAsString("family_name"));
        // Pas besoin d'appeler save() : l'entité est "managée", Hibernate écrit les changements au commit.
        return profile;
    }

    @Transactional
    public UserProfile updateCurrentContact(Jwt jwt, String phoneNumber, String city) {
        UserProfile profile = getOrCreateCurrent(jwt);
        profile.updateContact(phoneNumber, city);
        return profile;
    }

    @Transactional(readOnly = true)
    public UserProfile getById(UUID id) {
        return repository.findById(id).orElseThrow(() -> new UserProfileNotFoundException(id));
    }
}
