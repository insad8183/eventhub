package com.eventhub.user.profile;

import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Corps de PUT /api/users/me. Les champs sont facultatifs : null ou "" efface la valeur.
 * Les annotations sont vérifiées par @Valid dans le contrôleur -> 400 automatique si invalide.
 */
public record UpdateContactRequest(

        // Vide, ou : un "+" optionnel puis 6 à 30 chiffres, espaces, points ou tirets
        @Pattern(regexp = "^$|^\\+?[0-9 .-]{6,30}$", message = "numéro de téléphone invalide")
        String phoneNumber,

        @Size(max = 100)
        String city) {
}
