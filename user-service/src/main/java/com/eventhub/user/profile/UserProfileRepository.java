package com.eventhub.user.profile;

import org.springframework.data.jpa.repository.JpaRepository;

import java.util.UUID;

/** Spring Data génère l'implémentation : findById, save, findAll... sont fournis. */
public interface UserProfileRepository extends JpaRepository<UserProfile, UUID> {
}
