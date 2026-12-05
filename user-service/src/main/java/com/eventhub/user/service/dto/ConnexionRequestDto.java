package com.eventhub.user.service.dto;

import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;

import java.util.Locale;

/**
 * Données envoyées par le client pour se connecter (corps JSON de la requête).
 * Vérifiées par @Valid dans le contrôleur : une requête incomplète est rejetée en 400.
 */
public record ConnexionRequestDto(

        @NotBlank(message = "l'email est obligatoire")
        @Email
        String email,

        @NotBlank(message = "le mot de passe est obligatoire")
        String password) {

    /**
     * Même normalisation qu'à l'inscription (UserRequestDto) : "  Awa@Gmail.COM " -> "awa@gmail.com",
     * sinon un utilisateur inscrit en minuscules ne pourrait pas se connecter avec des majuscules.
     */
    public ConnexionRequestDto {
        email = (email == null) ? null : email.trim().toLowerCase(Locale.ROOT);
    }

    /** Le mot de passe n'apparaît jamais dans les logs. */
    @Override
    public String toString() {
        return "ConnexionRequestDto{email='" + email + "', password='****'}";
    }
}
