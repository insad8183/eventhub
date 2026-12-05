package com.eventhub.gateway.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.HttpMethod;
import org.springframework.security.config.annotation.web.reactive.EnableWebFluxSecurity;
import org.springframework.security.config.web.server.ServerHttpSecurity;
import org.springframework.security.web.server.SecurityWebFilterChain;

/**
 * Sécurité de la gateway. La gateway repose sur WebFlux (réactif) : on configure donc un
 * SecurityWebFilterChain (et non un SecurityFilterChain comme dans les services Spring MVC).
 * <p>
 * Sans cette classe, Spring Boot exige un JWT sur TOUTES les routes, y compris l'inscription
 * et la connexion : personne ne pourrait obtenir son premier token en passant par la gateway.
 */
@Configuration
@EnableWebFluxSecurity
public class SecurityConfig {

    @Bean
    SecurityWebFilterChain securityWebFilterChain(ServerHttpSecurity http) {
        return http
                // API sans état authentifiée par token : pas de session ni de cookie, donc pas de CSRF
                .csrf(ServerHttpSecurity.CsrfSpec::disable)
                .authorizeExchange(exchange -> exchange
                        .pathMatchers("/actuator/health/**", "/actuator/info").permitAll()
                        // Inscription et connexion : publiques, l'utilisateur n'a pas encore de token
                        .pathMatchers(HttpMethod.POST, "/api/users/inscription", "/api/users/connexion").permitAll()
                        // Tout le reste exige un JWT valide (vérifié à nouveau par chaque service)
                        .anyExchange().authenticated())
                .oauth2ResourceServer(oauth2 -> oauth2.jwt(jwt -> { }))
                .build();
    }
}
