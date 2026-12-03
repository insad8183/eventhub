package com.eventhub.user.service.dto;

import java.time.Instant;
import java.util.UUID;

/**
 * Ce que l'API renvoie au client pour un utilisateur (corps JSON de la réponse).
 * <p>
 * On ne renvoie jamais l'entité directement : on choisit ici exactement ce qui sort.
 * Si on ajoute un jour un champ interne à User, il ne fuitera pas dans l'API par accident.
 */
public record UserResponseDto(
        UUID id,
        String keycloakId,
        String firstName,
        String lastName,
        String email,
        String phone,
        Instant createdAt) {

}
