package com.gregperlinli.certvault.message;

import lombok.Getter;

import java.util.Arrays;
import java.util.List;

/**
 * What a message says. The web UI has a text for each.
 *
 * @author gregPerlinLi
 * @since 2026-12-30
 */
@Getter
public enum MessageKind {

    CLI_REQUEST(Category.REQUEST),
    CROSS_REQUEST(Category.REQUEST),
    CROSS_APPROVED(Category.REQUEST),
    CROSS_REJECTED(Category.REQUEST),

    SSL_EXPIRING(Category.EXPIRY),
    CA_EXPIRING(Category.EXPIRY),
    TOKEN_EXPIRING(Category.EXPIRY),

    PASSWORD_CHANGED(Category.ACCOUNT),
    PASSWORD_RESET(Category.ACCOUNT),
    PASSKEY_ADDED(Category.ACCOUNT),
    PASSKEY_REMOVED(Category.ACCOUNT),
    ROLE_CHANGED(Category.ACCOUNT),
    APP_AUTHORIZED(Category.ACCOUNT),
    /** A replaced refresh token of the web UI came back, the session was ended */
    SESSION_REUSED(Category.ACCOUNT),
    /** The same for an authorized application */
    APP_REUSED(Category.ACCOUNT),

    CA_BOUND(Category.CA),
    CA_UNBOUND(Category.CA),
    CA_DISABLED(Category.CA),
    CA_ENABLED(Category.CA),
    CA_REVOKED(Category.CA),

    ANNOUNCEMENT(Category.ANNOUNCEMENT);

    public enum Category {
        REQUEST, EXPIRY, ACCOUNT, CA, ANNOUNCEMENT
    }

    private final Category category;

    MessageKind(Category category) {
        this.category = category;
    }

    static List<String> of(Category category) {
        return Arrays.stream(values()).filter(k -> k.category == category).map(Enum::name).toList();
    }
}
