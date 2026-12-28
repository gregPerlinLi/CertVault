package com.gregperlinli.certvault.security;

import tools.jackson.databind.JsonNode;

/**
 * How a user confirms a sensitive operation: with the account password, or with the answer of a passkey
 *
 * @param password account password
 * @param passkey  answer to the challenge of {@code POST /api/v1/user/passkey/confirm/options}, takes precedence
 * @author gregPerlinLi
 * @since 2026-12-25
 */
public record IdentityProof(String password, JsonNode passkey) {

    /** From the {@code password} and {@code passkey} fields of a request body */
    public static IdentityProof of(JsonNode body) {
        return new IdentityProof(body.path("password").asString(), body.get("passkey"));
    }

    public boolean usesPasskey() {
        return passkey != null && !passkey.isNull() && !passkey.isMissingNode();
    }

    /** For the audit log */
    public static String method(JsonNode passkey) {
        return new IdentityProof(null, passkey).usesPasskey() ? "passkey" : "password";
    }

    @Override
    public String toString() {
        return "IdentityProof[" + method(passkey) + "]";
    }
}
