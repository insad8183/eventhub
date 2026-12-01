package com.eventhub.user.config;

import org.junit.jupiter.api.Test;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

/** Test unitaire pur : pas de Spring, pas de Docker, il s'exécute en quelques millisecondes. */
class KeycloakRealmRoleConverterTest {

    private final KeycloakRealmRoleConverter converter = new KeycloakRealmRoleConverter();

    @Test
    void convertitLesRolesDuRealmEnAutoritesPrefixees() {
        Jwt jwt = jwtWithClaim("realm_access", Map.of("roles", List.of("USER", "ADMIN")));

        assertThat(converter.convert(jwt))
                .extracting(GrantedAuthority::getAuthority)
                .containsExactlyInAnyOrder("ROLE_USER", "ROLE_ADMIN");
    }

    @Test
    void renvoieUneListeVideSansClaimRealmAccess() {
        Jwt jwt = jwtWithClaim("scope", "openid");

        assertThat(converter.convert(jwt)).isEmpty();
    }

    private static Jwt jwtWithClaim(String name, Object value) {
        return Jwt.withTokenValue("token").header("alg", "none").claim(name, value).build();
    }
}
