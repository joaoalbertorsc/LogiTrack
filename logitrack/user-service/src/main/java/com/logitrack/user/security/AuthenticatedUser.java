package com.logitrack.user.security;

import java.util.EnumSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;

import com.logitrack.user.entity.Role;
import org.springframework.security.oauth2.jwt.Jwt;

/**
 * The caller of the current request, extracted from the validated JWT. Services receive this
 * value object instead of touching the security context so they stay easy to unit test.
 */
public record AuthenticatedUser(UUID id, String name, String email, Set<Role> roles) {

    public static AuthenticatedUser from(Jwt jwt) {
        Set<Role> roles = EnumSet.noneOf(Role.class);
        List<String> claim = jwt.getClaimAsStringList("roles");
        if (claim != null) {
            for (String value : claim) {
                try {
                    roles.add(Role.valueOf(value));
                } catch (IllegalArgumentException ignored) {
                    // Unknown roles carry no privileges here.
                }
            }
        }
        return new AuthenticatedUser(UUID.fromString(jwt.getSubject()), jwt.getClaimAsString("name"),
                jwt.getClaimAsString("email"), roles);
    }

    public boolean hasRole(Role role) {
        return roles.contains(role);
    }

    public boolean isAdmin() {
        return hasRole(Role.ADMIN);
    }
}
