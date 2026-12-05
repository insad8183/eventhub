package com.eventhub.user.service.dto;

import com.eventhub.user.domain.UtilisateurRole;
import jakarta.validation.constraints.Email;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

import java.util.Locale;

/**
 * Données envoyées par le client pour créer un utilisateur (corps JSON de la requête).
 * <p>
 * Reprend les champs de l'entité User, sauf ceux que le client ne doit pas fournir :
 * id (généré par Hibernate), keycloakId (attribué par Keycloak) et createdAt (rempli à l'INSERT).
 * Le mot de passe n'est pas stocké dans notre base : il sera transmis à Keycloak.
 * <p>
 * Les annotations sont vérifiées par @Valid dans le contrôleur : une requête invalide
 * est rejetée avec une erreur 400 avant même d'arriver au service.
 */
public record UserRequestDto(

        @NotBlank(message = "le prénom est obligatoire")
        @Size(max = 100)
        String firstName,

        @NotBlank(message = "le nom est obligatoire")
        @Size(max = 100)
        String lastName,

        // 255 = taille de la colonne users.email : au-delà, 400 ici plutôt que 500 à l'INSERT
        @NotBlank(message = "l'email est obligatoire")
        @Email
        @Size(max = 255, message = "l'email ne doit pas dépasser 255 caractères")
        String email,

        /*
         * Saisie souple : "+221" est facultatif (il est affiché d'office dans le formulaire)
         * et les espaces sont acceptés. Exemples valides : "771234567", "77 123 45 67",
         * "+221771234567", "+221 77 123 45 67". User.register() le normalise en "+221771234567".
         */
        @Pattern(regexp = "^(\\+221 ?)?(70|75|76|77|78) ?[0-9]{3} ?[0-9]{2} ?[0-9]{2}$",
                message = "numéro invalide : 9 chiffres commençant par 70, 75, 76, 77 ou 78 (ex. 77 123 45 67)")
        String phone,

        /*
         * Au moins 8 caractères, dont au moins : un chiffre, une lettre majuscule
         * et un caractère spécial (tout ce qui n'est ni lettre ni chiffre : @ # $ % ! - _ ...).
         * Chaque (?=.*X) est un "lookahead" : il vérifie que X apparaît quelque part,
         * sans consommer de caractère ; on peut donc enchaîner plusieurs conditions.
         * (?s) : le "." accepte aussi les retours à la ligne, sinon un mot de passe
         * valide contenant un saut de ligne serait refusé à tort.
         * La comparaison avec confirmPassword est faite dans le service.
         */
        @NotBlank(message = "le mot de passe est obligatoire")
        @Size(min = 8, message = "le mot de passe doit contenir au moins 8 caractères")
        @Pattern(regexp = "(?s)^(?=.*[0-9])(?=.*[A-Z])(?=.*[^A-Za-z0-9]).*$",
                message = "le mot de passe doit contenir au moins un chiffre, une lettre majuscule et un caractère spécial (ex. @)")
        String password,

        @NotBlank(message = "la confirmation du mot de passe est obligatoire")
        @Size(min = 8, message = "la confirmation du mot de passe doit contenir au moins 8 caractères")
        String confirmPassword,

        /*
         * Type d'utilisateur choisi à l'inscription : "USER" ou "ORGANIZER" dans le JSON.
         * Facultatif : absent -> USER (voir le constructeur compact).
         * Une valeur inconnue (ex. "SUPER") est refusée en 400 dès la lecture du JSON.
         * ADMIN est refusé par UserService : on ne peut pas se donner ce rôle soi-même.
         */
        UtilisateurRole utilisateurRole) {

    /**
     * Constructeur compact : Java l'exécute à chaque création du record, donc AVANT
     * la validation @Valid et avant que le service ne reçoive le DTO.
     * L'email est normalisé ici une seule fois : existsByEmail, le save et Keycloak
     * reçoivent tous exactement la même valeur. "  Alice@Gmail.COM " devient "alice@gmail.com".
     * Locale.ROOT : résultat identique quelle que soit la langue du système
     * (en turc, "I".toLowerCase() ne donne pas "i").
     */
    public UserRequestDto {
        email = (email == null) ? null : email.trim().toLowerCase(Locale.ROOT);
        // Espaces autour des noms retirés ICI, pour que Keycloak et la base reçoivent exactement la même valeur
        firstName = (firstName == null) ? null : firstName.trim();
        lastName = (lastName == null) ? null : lastName.trim();
        // Téléphone facultatif : un champ laissé vide ("" ou "  ") veut dire "pas de numéro".
        // null n'est pas contrôlé par @Pattern, alors que "" serait refusé par la regex.
        phone = (phone == null || phone.isBlank()) ? null : phone;
        // Rôle non précisé : participant par défaut
        utilisateurRole = (utilisateurRole == null) ? UtilisateurRole.USER : utilisateurRole;
    }

    /**
     * Un record affiche tous ses champs dans toString() : on masque les mots de passe
     * pour qu'ils n'apparaissent jamais dans les logs.
     */
    @Override
    public String toString() {
        return "UserRequestDto{" +
                "firstName='" + firstName + '\'' +
                ", lastName='" + lastName + '\'' +
                ", email='" + email + '\'' +
                ", phone='" + phone + '\'' +
                ", password='****'" +
                ", confirmPassword='****'" +
                ", utilisateurRole=" + utilisateurRole +
                '}';
    }
}
