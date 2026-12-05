package com.eventhub.user.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.method.configuration.EnableMethodSecurity;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.http.SessionCreationPolicy;
import org.springframework.security.oauth2.server.resource.authentication.JwtAuthenticationConverter;
import org.springframework.security.web.SecurityFilterChain;

/**
 * Sécurité du user-service : c'est un "resource server" OAuth2.
 * Chaque requête doit porter un header "Authorization: Bearer <JWT Keycloak>" ;
 * Spring vérifie la signature (clés publiques JWKS du realm), l'issuer et l'expiration.
 * <p>
 * La gateway vérifie déjà le JWT, mais chaque service le revérifie : on ne fait pas confiance
 * au réseau interne (principe "zero trust" / défense en profondeur).
 */
@Configuration
@EnableMethodSecurity // active @PreAuthorize sur les méthodes des contrôleurs
public class SecurityConfig {

    @Bean
    SecurityFilterChain securityFilterChain(HttpSecurity http) throws Exception {
        http
                // API sans état, authentifiée par token : pas de session ni de cookie, donc pas de CSRF
                .csrf(csrf -> csrf.disable())
                .sessionManagement(s -> s.sessionCreationPolicy(SessionCreationPolicy.STATELESS))
                .authorizeHttpRequests(auth -> auth
                        .requestMatchers("/actuator/health/**", "/actuator/info").permitAll()
                        // Inscription et connexion : publiques, l'utilisateur n'a pas encore de token
                        .requestMatchers(HttpMethod.POST, "/api/users/inscription", "/api/users/connexion").permitAll()
                        .anyRequest().authenticated())
                .oauth2ResourceServer(oauth2 -> oauth2
                        .jwt(jwt -> jwt.jwtAuthenticationConverter(jwtAuthenticationConverter())));
        return http.build();
    }

    private JwtAuthenticationConverter jwtAuthenticationConverter() {
        JwtAuthenticationConverter converter = new JwtAuthenticationConverter();
        converter.setJwtGrantedAuthoritiesConverter(new KeycloakRealmRoleConverter());
        // authentication.getName() renverra "alice" plutôt que l'UUID du sub (plus lisible dans les logs)
        converter.setPrincipalClaimName("preferred_username");
        return converter;
    }
}
