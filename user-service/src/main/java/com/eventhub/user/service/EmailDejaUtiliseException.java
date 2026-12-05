package com.eventhub.user.service;

import lombok.Getter;

/**
 * L'email est déjà pris (dans notre base ou dans Keycloak) : réponse HTTP 409 Conflict.
 * <p>
 * L'email est gardé dans l'exception (getEmail()) mais PAS dans le message :
 * c'est une donnée personnelle, et les messages d'exception finissent souvent dans les logs.
 */
@Getter
public class EmailDejaUtiliseException extends RuntimeException {

    private final String email;

    public EmailDejaUtiliseException(String email) {
        super("cet email est déjà utilisé");
        this.email = email;
    }
}
