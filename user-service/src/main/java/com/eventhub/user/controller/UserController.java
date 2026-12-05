package com.eventhub.user.controller;

import com.eventhub.user.service.UserService;
import com.eventhub.user.service.dto.ConnexionRequestDto;
import com.eventhub.user.service.dto.OAuthIdpTokenResponseDTO;
import com.eventhub.user.service.dto.UserRequestDto;
import com.eventhub.user.service.dto.UserResponseDto;
import jakarta.validation.Valid;
import lombok.RequiredArgsConstructor;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

/**
 * Point d'entrée HTTP des utilisateurs. Le contrôleur reste fin : il reçoit la requête,
 * fait valider le DTO (@Valid) et délègue tout le travail à {@link UserService}.
 * <p>
 * Les erreurs (400, 401, 403, 409, 503) sont traduites en ProblemDetail par {@link GlobalExceptionHandler}.
 * Une requête invalide (@Valid) est rejetée en 400 avant même d'arriver au service.
 */
@RestController
@RequestMapping("/api/users")
@RequiredArgsConstructor
public class UserController {

    private final UserService userService;

    /**
     * Inscription : crée le compte dans Keycloak puis le profil dans notre base.
     * Public (pas de token) : la personne n'a pas encore de compte.
     *
     * @return 201 Created avec le profil créé
     */
    @PostMapping("/inscription")
    @ResponseStatus(HttpStatus.CREATED)
    public UserResponseDto inscription(@Valid @RequestBody UserRequestDto dto) {
        return userService.inscription(dto);
    }

    /**
     * Connexion : renvoie les tokens Keycloak (access_token, refresh_token...).
     * Public (pas de token) : c'est justement ici qu'on en obtient un.
     *
     * @return 200 OK avec les tokens
     */
    @PostMapping("/connexion")
    public OAuthIdpTokenResponseDTO connexion(@Valid @RequestBody ConnexionRequestDto dto) {
        return userService.connexion(dto);
    }
}
