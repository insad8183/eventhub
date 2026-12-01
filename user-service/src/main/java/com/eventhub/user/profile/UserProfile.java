package com.eventhub.user.profile;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import jakarta.persistence.Version;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UpdateTimestamp;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;

/**
 * Profil EventHub d'un utilisateur Keycloak (table user_profiles, créée par Flyway V1).
 * <p>
 * Deux familles de champs :
 * <ul>
 *   <li>l'<b>identité</b> (username, email, nom) : Keycloak en est la source de vérité,
 *       on la recopie depuis le JWT à chaque appel de /me ({@link #syncIdentity}) ;</li>
 *   <li>les <b>coordonnées</b> (téléphone, ville) : propres à EventHub,
 *       l'utilisateur les modifie lui-même ({@link #updateContact}).</li>
 * </ul>
 * Pas de setters publics : on ne modifie l'entité qu'à travers des méthodes qui ont un sens métier.
 */
@Entity
@Table(name = "user_profiles")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // JPA exige un constructeur sans argument
public class UserProfile {

    /** Le "sub" du JWT Keycloak : on l'assigne nous-mêmes, pas de génération automatique. */
    @Id
    private UUID id;

    @Column(nullable = false, unique = true, length = 100)
    private String username;

    private String email;

    private String firstName;  // colonne first_name : Spring convertit camelCase -> snake_case

    private String lastName;

    @Column(length = 30)
    private String phoneNumber;

    @Column(length = 100)
    private String city;

    /**
     * Verrou optimiste. Bonus : comme l'id est assigné à la main, Spring Data se sert de
     * version == null pour savoir que l'entité est nouvelle (INSERT direct, sans SELECT préalable).
     */
    @Version
    private Long version;

    @CreationTimestamp
    @Column(nullable = false, updatable = false)
    private Instant createdAt;

    @UpdateTimestamp
    @Column(nullable = false)
    private Instant updatedAt;

    private UserProfile(UUID id, String username) {
        this.id = Objects.requireNonNull(id);
        this.username = Objects.requireNonNull(username);
    }

    /** Crée le profil d'un utilisateur qui se connecte pour la première fois. */
    public static UserProfile create(UUID id, String username) {
        return new UserProfile(id, username);
    }

    /**
     * Recopie l'identité venue de Keycloak. Hibernate ne déclenche un UPDATE
     * que si une valeur a réellement changé (dirty checking).
     */
    public void syncIdentity(String username, String email, String firstName, String lastName) {
        this.username = Objects.requireNonNull(username);
        this.email = email;
        this.firstName = firstName;
        this.lastName = lastName;
    }

    /** Remplace les coordonnées (sémantique PUT : une valeur absente ou vide efface le champ). */
    public void updateContact(String phoneNumber, String city) {
        this.phoneNumber = blankToNull(phoneNumber);
        this.city = blankToNull(city);
    }

    private static String blankToNull(String value) {
        return (value == null || value.isBlank()) ? null : value.trim();
    }
}
