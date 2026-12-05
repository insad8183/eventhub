package com.eventhub.user.service;

/** password et confirmPassword sont différents : faute du client, réponse HTTP 400. */
public class PasswordMismatchException extends RuntimeException {

    public PasswordMismatchException() {
        super("le mot de passe et sa confirmation sont différents");
    }
}
