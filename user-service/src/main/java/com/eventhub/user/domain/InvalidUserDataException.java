package com.eventhub.user.domain;

/**
 * Levée par l'entité User quand une donnée viole une de ses règles (nom vide, téléphone invalide...).
 * Traduite en 400 Bad Request par GlobalExceptionHandler.
 * <p>
 * Exception dédiée plutôt qu'IllegalArgumentException directement : Spring et les bibliothèques
 * lèvent aussi des IllegalArgumentException pour des bugs internes, qui ne doivent pas
 * devenir des 400 "c'est la faute du client".
 */
public class InvalidUserDataException extends IllegalArgumentException {

    public InvalidUserDataException(String message) {
        super(message);
    }
}
