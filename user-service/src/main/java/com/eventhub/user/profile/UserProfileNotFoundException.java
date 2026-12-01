package com.eventhub.user.profile;

import java.util.UUID;

/** Levée quand on cherche un profil qui n'existe pas ; traduite en 404 par GlobalExceptionHandler. */
public class UserProfileNotFoundException extends RuntimeException {

    public UserProfileNotFoundException(UUID id) {
        super("Aucun profil pour l'utilisateur " + id);
    }
}
