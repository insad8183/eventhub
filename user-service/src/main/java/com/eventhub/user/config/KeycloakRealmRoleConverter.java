package com.eventhub.user.config;

import org.springframework.core.convert.converter.Converter;
import org.springframework.security.core.GrantedAuthority;
import org.springframework.security.core.authority.SimpleGrantedAuthority;
import org.springframework.security.oauth2.jwt.Jwt;

import java.util.Collection;
import java.util.List;
import java.util.Map;

/**
 * Traduit les rôles Keycloak en autorités Spring Security.
 * <p>
 * Keycloak place les rôles du realm dans un claim imbriqué :
 * <pre>"realm_access": { "roles": ["USER", "ADMIN"] }</pre>
 * Par défaut Spring ne lit que le claim "scope" : sans ce convertisseur, hasRole('ADMIN') serait toujours faux.
 * On préfixe par "ROLE_" car hasRole('ADMIN') cherche l'autorité "ROLE_ADMIN".
 */
public class KeycloakRealmRoleConverter implements Converter<Jwt, Collection<GrantedAuthority>> {

    @Override
    public Collection<GrantedAuthority> convert(Jwt jwt) {
        Map<String, Object> realmAccess = jwt.getClaimAsMap("realm_access");
        if (realmAccess == null || !(realmAccess.get("roles") instanceof Collection<?> roles)) {
            return List.of();
        }
        return roles.stream()
                .map(role -> (GrantedAuthority) new SimpleGrantedAuthority("ROLE_" + role))
                .toList();
    }
}
