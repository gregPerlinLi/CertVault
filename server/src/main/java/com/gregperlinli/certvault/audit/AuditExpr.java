package com.gregperlinli.certvault.audit;

import com.gregperlinli.certvault.domain.dto.UpdateUserProfileDTO;

import java.util.ArrayList;
import java.util.List;

/**
 * Helpers for {@link Audited} expressions, used as {@code T(com.gregperlinli.certvault.audit.AuditExpr).method(...)}
 *
 * @author gregPerlinLi
 * @since 2026-12-11
 */
public final class AuditExpr {

    private AuditExpr() {
    }

    /**
     * Whether a profile update sets a new password
     */
    public static boolean setsPassword(UpdateUserProfileDTO dto) {
        return dto != null && dto.getNewPassword() != null && !dto.getNewPassword().isEmpty();
    }

    /**
     * Names of the profile fields being changed (never their values for secrets)
     */
    public static List<String> fields(UpdateUserProfileDTO dto) {
        List<String> fields = new ArrayList<>();
        if ( dto == null ) {
            return fields;
        }
        if ( dto.getDisplayName() != null ) {
            fields.add("displayName");
        }
        if ( dto.getEmail() != null ) {
            fields.add("email");
        }
        if ( setsPassword(dto) ) {
            fields.add("password");
        }
        if ( Boolean.TRUE.equals(dto.getRemovePasskeys()) ) {
            fields.add("passkeys");
        }
        if ( Boolean.TRUE.equals(dto.getRevokeTokens()) ) {
            fields.add("tokens");
        }
        return fields;
    }
}
