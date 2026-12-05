package com.eventhub.user.domain;

/**
 * Les différents types d'utilisateurs d'EventHub.
 * <p>
 * Chaque valeur porte EXACTEMENT le nom d'un rôle du realm Keycloak "eventhub" : {@code name()}
 * sert directement de nom de rôle lors de l'assignation (USER, ORGANIZER, ADMIN).
 * Ce rôle apparaît ensuite dans realm_access.roles du JWT, et les services le vérifient
 * (ex. {@code @PreAuthorize("hasRole('ORGANIZER')")}).
 */
public enum UtilisateurRole {

    /** Participant : consulte les événements et réserve des places. */
    USER(true),

    /** Organisateur : crée et gère ses propres événements. */
    ORGANIZER(true),

    /**
     * Administrateur : gère toute la plateforme.
     * Ne peut PAS être choisi à l'inscription (route publique) : sinon n'importe qui
     * pourrait se donner tous les droits. Il est attribué par un administrateur existant.
     */
    ADMIN(false);

    private final boolean autoriseALInscription;

    UtilisateurRole(boolean autoriseALInscription) {
        this.autoriseALInscription = autoriseALInscription;
    }

    /** Indique si une personne peut choisir ce rôle elle-même en s'inscrivant. */
    public boolean estAutoriseALInscription() {
        return autoriseALInscription;
    }
}
