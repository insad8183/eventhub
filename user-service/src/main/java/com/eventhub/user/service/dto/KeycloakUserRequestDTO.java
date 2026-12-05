package com.eventhub.user.service.dto;

import lombok.Getter;

import java.util.List;

/**
 * Corps JSON envoyé à Keycloak pour créer un utilisateur (POST .../admin/realms/eventhub/users).
 * Jackson le convertit en JSON grâce aux getters générés par Lombok.
 * <p>
 * Construit à partir de la demande d'inscription : le username est l'email,
 * donc l'utilisateur se connectera avec son adresse email.
 */
@Getter
public class KeycloakUserRequestDTO {

    private final String username;
    private final String email;
    private final String firstName;
    private final String lastName;
    /** Compte actif dès la création. */
    private final boolean enabled;
    /** L'email n'a pas encore été vérifié (pas d'envoi d'email de confirmation pour l'instant). */
    private final boolean emailVerified;
    /** Mot de passe initial du compte. */
    private final List<CredentialDTO> credentials;

    public KeycloakUserRequestDTO(UserRequestDto dto) {
        this.username = dto.email();
        this.email = dto.email();
        this.firstName = dto.firstName();
        this.lastName = dto.lastName();
        this.enabled = true;
        this.emailVerified = false;
        this.credentials = List.of(new CredentialDTO("password", dto.password(), false));
    }

    /**
     * Mot de passe envoyé à Keycloak. temporary = false : l'utilisateur n'aura pas à le changer
     * à sa première connexion.
     */
    public record CredentialDTO(String type, String value, boolean temporary) {

        /** Le mot de passe n'apparaît jamais dans les logs. */
        @Override
        public String toString() {
            return "CredentialDTO{type='" + type + "', value='****', temporary=" + temporary + '}';
        }
    }

    @Override
    public String toString() {
        return "KeycloakUserRequestDTO{username='" + username + "', firstName='" + firstName + "', lastName='" + lastName
                + "', enabled=" + enabled + ", credentials=" + credentials + '}';
    }
}
