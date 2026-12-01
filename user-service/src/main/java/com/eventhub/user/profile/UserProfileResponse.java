package com.eventhub.user.profile;

import java.time.Instant;
import java.util.UUID;

/**
 * Ce que l'API renvoie. On n'expose jamais l'entité JPA directement :
 * le contrat JSON reste stable même si la table évolue (et la colonne version reste interne).
 */
public record UserProfileResponse(
        UUID id,
        String username,
        String email,
        String firstName,
        String lastName,
        String phoneNumber,
        String city,
        Instant createdAt) {

    public static UserProfileResponse from(UserProfile p) {
        return new UserProfileResponse(
                p.getId(), p.getUsername(), p.getEmail(), p.getFirstName(), p.getLastName(),
                p.getPhoneNumber(), p.getCity(), p.getCreatedAt());
    }
}
