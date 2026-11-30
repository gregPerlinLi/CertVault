package com.gregperlinli.certvault.security;

import java.util.Arrays;
import java.util.LinkedHashSet;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Scopes of API tokens
 *
 * @author gregPerlinLi
 * @since 2026-11-30
 */
public enum TokenScope {
    /**
     * Read-only access (GET / HEAD)
     */
    READ("read"),
    /**
     * Modifying access (all methods)
     */
    WRITE("write"),
    /**
     * Use the ADMIN / SUPERADMIN role of the owner
     */
    ADMIN("admin");

    private final String value;

    TokenScope(String value) {
        this.value = value;
    }

    public String getValue() {
        return value;
    }

    public String authority() {
        return "SCOPE_" + value;
    }

    public static boolean isValid(String value) {
        return Arrays.stream(values()).anyMatch(s -> s.value.equals(value));
    }

    public static Set<String> all() {
        return Arrays.stream(values()).map(TokenScope::getValue).collect(Collectors.toCollection(LinkedHashSet::new));
    }

    public static Set<String> parse(String joined) {
        if ( joined == null || joined.isBlank() ) {
            return new LinkedHashSet<>();
        }
        return Arrays.stream(joined.split(","))
                .map(String::trim)
                .filter(TokenScope::isValid)
                .collect(Collectors.toCollection(LinkedHashSet::new));
    }
}
