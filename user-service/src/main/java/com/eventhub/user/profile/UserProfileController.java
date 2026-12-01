package com.eventhub.user.profile;

import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.security.access.prepost.PreAuthorize;
import org.springframework.security.core.annotation.AuthenticationPrincipal;
import org.springframework.security.oauth2.jwt.Jwt;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * API REST des profils. La gateway route /api/users/** vers ce service (port 8081).
 * Le contrôleur reste fin : il traduit HTTP <-> Java et délègue tout au service.
 */
@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UserProfileController {

    private final UserProfileService service;

    /** Profil de l'utilisateur connecté. @AuthenticationPrincipal injecte le JWT vérifié. */
    @GetMapping("/me")
    public UserProfileResponse me(@AuthenticationPrincipal Jwt jwt) {
        return UserProfileResponse.from(service.getOrCreateCurrent(jwt));
    }

    @PutMapping("/me")
    public UserProfileResponse updateMe(@AuthenticationPrincipal Jwt jwt,
                                        @Valid @RequestBody UpdateContactRequest request) {
        return UserProfileResponse.from(
                service.updateCurrentContact(jwt, request.phoneNumber(), request.city()));
    }

    /** Consultation d'un profil quelconque : réservée aux administrateurs (rôle Keycloak ADMIN). */
    @GetMapping("/{id}")
    @PreAuthorize("hasRole('ADMIN')")
    public UserProfileResponse byId(@PathVariable UUID id) {
        return UserProfileResponse.from(service.getById(id));
    }
}
