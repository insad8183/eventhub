package com.eventhub.user.domain;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.Id;
import jakarta.persistence.Table;
import lombok.AccessLevel;
import lombok.Getter;
import lombok.NoArgsConstructor;
import org.hibernate.annotations.CreationTimestamp;
import org.hibernate.annotations.UuidGenerator;
import org.hibernate.proxy.HibernateProxy;

import java.time.Instant;
import java.util.Objects;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * Utilisateur EventHub.
 * <p>
 * Le compte (mot de passe, rôles) vit dans Keycloak ; {@link #keycloakId} relie
 * cette ligne à l'utilisateur Keycloak correspondant pour synchroniser les deux systèmes.
 * <p>
 * Table "users" et non "user" : USER est un mot réservé en PostgreSQL.
 * <p>
 * L'entité protège ses données : pas de setter. On crée un utilisateur uniquement avec
 * {@link #register} ; seuls le nom ({@link #rename}) et le téléphone ({@link #changePhone}) se modifient.
 * Les DTO valident les saisies en amont (erreur 400 lisible) ; l'entité revérifie quand même
 * ses invariants, car elle peut être modifiée par un autre chemin que l'API (Kafka, admin, tests).
 * Une violation lève InvalidUserDataException, traduite en 400 par GlobalExceptionHandler.
 */
@Entity
@Table(name = "users")
@Getter
@NoArgsConstructor(access = AccessLevel.PROTECTED) // pour JPA uniquement : le code métier passe par register()
public class User {

    static final int NAME_MAX_LENGTH = 100;

    /** Format final d'un mobile sénégalais : +221, préfixe 70/75/76/77/78, puis 7 chiffres. */
    private static final Pattern SENEGAL_PHONE = Pattern.compile("^\\+221(70|75|76|77|78)[0-9]{7}$");

    /**
     * Identifiant INTERNE au user-service : UUID aléatoire (version 4) généré par Hibernate.
     * Ce n'est PAS une séquence (pas de compteur 1, 2, 3...) et ce n'est PAS l'id Keycloak.
     * <p>
     * ⚠ Les autres services (booking-service...) reçoivent le JWT et ne connaissent que son "sub",
     * c'est-à-dire {@link #keycloakId}. C'est donc keycloakId, et jamais cet id, qui sert
     * d'identifiant utilisateur partagé entre les services.
     */
    @Id
    @GeneratedValue
    @UuidGenerator(style = UuidGenerator.Style.RANDOM)
    private UUID id;

    /**
     * Le "sub" du JWT Keycloak : identifiant utilisateur partagé avec les autres services.
     * Unique : un utilisateur Keycloak = un seul User.
     */
    @Column(name = "keycloak_id", nullable = false, unique = true, length = 36)
    private String keycloakId;

    @Column(name = "first_name", nullable = false, length = NAME_MAX_LENGTH)
    private String firstName;

    @Column(name = "last_name", nullable = false, length = NAME_MAX_LENGTH)
    private String lastName;

    /**
     * Unique : une adresse email ne peut appartenir qu'à un seul utilisateur.
     * Toujours en minuscules et sans espaces autour (normalisée par UserRequestDto).
     */
    @Column(nullable = false, unique = true)
    private String email;

    /**
     * Mobile sénégalais, toujours stocké au format normalisé "+221771234567".
     * La saisie est souple, voir {@link #normalizePhone(String)}.
     */
    @Column(length = 13)
    private String phone;

    /** Rempli automatiquement par Hibernate à l'INSERT, jamais modifié ensuite. */
    @CreationTimestamp
    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    private User(String keycloakId, String firstName, String lastName, String email, String phone) {
        this.keycloakId = Objects.requireNonNull(keycloakId, "keycloakId");
        this.email = Objects.requireNonNull(email, "email");
        rename(firstName, lastName);
        changePhone(phone);
    }

    /**
     * Seule façon de créer un utilisateur : tous les champs obligatoires sont fournis d'un coup,
     * donc un User ne peut jamais exister à moitié rempli.
     */
    public static User register(String keycloakId, String firstName, String lastName,
                                String email, String phone) {
        return new User(keycloakId, firstName, lastName, email, phone);
    }

    /**
     * Change le prénom et le nom. Remplace les anciens setters, qui acceptaient null,
     * le vide ou une valeur trop longue (erreur 500 seulement au moment du flush).
     * Les espaces autour sont retirés : "  Awa  " devient "Awa".
     */
    public void rename(String firstName, String lastName) {
        this.firstName = cleanName(firstName, "firstName");
        this.lastName = cleanName(lastName, "lastName");
    }

    /** Modifie le téléphone en appliquant la même normalisation et le même contrôle qu'à la création. */
    public void changePhone(String phone) {
        this.phone = normalizePhone(phone);
    }

    private static String cleanName(String value, String field) {
        if (value == null) {
            throw new InvalidUserDataException(field + " est obligatoire");
        }
        String trimmed = value.trim();
        if (trimmed.isEmpty()) {
            throw new InvalidUserDataException(field + " ne doit pas être vide");
        }
        if (trimmed.length() > NAME_MAX_LENGTH) {
            throw new InvalidUserDataException(field + " ne doit pas dépasser " + NAME_MAX_LENGTH + " caractères");
        }
        return trimmed;
    }

    /**
     * Le "+221" est affiché d'office dans le formulaire : l'utilisateur ne tape que son numéro.
     * Formats acceptés, tous enregistrés sous la forme "+221771234567" :
     * "771234567", "77 123 45 67", "+221771234567", "+221 77 123 45 67".
     * Vide ou null -> pas de téléphone. Tout autre format lève InvalidUserDataException
     * (ex. "00221771234567" donnerait "+22100221771234567", 18 caractères pour une colonne de 13).
     */
    static String normalizePhone(String phone) {
        if (phone == null || phone.isBlank()) {
            return null;
        }
        String digits = phone.replace(" ", "");
        String normalized = digits.startsWith("+221") ? digits : "+221" + digits;
        if (!SENEGAL_PHONE.matcher(normalized).matches()) {
            throw new InvalidUserDataException("numéro de téléphone sénégalais invalide (attendu : 9 chiffres commençant par 70, 75, 76, 77 ou 78)");
        }
        return normalized;
    }

    /*
     * equals / hashCode adaptés à JPA (on n'utilise pas @Data ou @EqualsAndHashCode de Lombok) :
     * - deux User sont égaux s'ils ont le même id ; un User pas encore enregistré (id null)
     *   n'est égal qu'à lui-même ;
     * - hashCode est constant (basé sur la classe) : il ne change pas quand l'id est attribué
     *   à l'INSERT, sinon un User placé dans un HashSet avant save() y deviendrait introuvable ;
     * - Hibernate peut renvoyer un "proxy" (sous-classe générée) : on compare la vraie classe.
     */
    @Override
    public final boolean equals(Object o) {
        if (this == o) return true;
        if (o == null) return false;
        if (effectiveClass(this) != effectiveClass(o)) return false;
        User other = (User) o;
        return id != null && Objects.equals(id, other.getId());
    }

    @Override
    public final int hashCode() {
        return effectiveClass(this).hashCode();
    }

    private static Class<?> effectiveClass(Object o) {
        return o instanceof HibernateProxy proxy
                ? proxy.getHibernateLazyInitializer().getPersistentClass()
                : o.getClass();
    }

    /**
     * Pas d'email ni de téléphone : ce sont des données personnelles,
     * elles ne doivent pas se retrouver dans les logs (log.info("{}", user)).
     */
    @Override
    public String toString() {
        return "User{" +
                "id=" + id +
                ", keycloakId='" + keycloakId + '\'' +
                ", firstName='" + firstName + '\'' +
                ", lastName='" + lastName + '\'' +
                ", createdAt=" + createdAt +
                '}';
    }
}
