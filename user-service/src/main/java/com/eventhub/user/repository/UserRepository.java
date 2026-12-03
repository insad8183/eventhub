package com.eventhub.user.repository;

import com.eventhub.user.domain.User;
import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

/**
 * Accès à la table users. Spring Data génère l'implémentation au démarrage :
 * save, findById, findAll, deleteById... sont fournis par JpaRepository<User, UUID>
 * (User = l'entité, UUID = le type de son id).
 * <p>
 * Les méthodes ci-dessous sont des "query methods" : Spring Data lit leur nom
 * et en déduit la requête SQL, sans qu'on ait à l'écrire.
 */
public interface UserRepository extends JpaRepository<User, UUID> {

    /**
     * Un utilisateur Keycloak est-il déjà enregistré chez nous ?
     * Requête générée : SELECT ... FROM users WHERE keycloak_id = ? (LIMIT 1)
     */
    boolean existsByKeycloakId(String keycloakId);

    /**
     * Cet email est-il déjà utilisé ? À appeler avant la création pour renvoyer
     * une erreur claire plutôt que de heurter la contrainte unique uk_users_email.
     * Requête générée : SELECT ... FROM users WHERE email = ? (LIMIT 1)
     */
    boolean existsByEmail(String email);
}
