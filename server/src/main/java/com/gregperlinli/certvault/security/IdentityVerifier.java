package com.gregperlinli.certvault.security;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gregperlinli.certvault.constant.ResultStatusCodeConstant;
import com.gregperlinli.certvault.domain.entities.LoginRecord;
import com.gregperlinli.certvault.domain.entities.User;
import com.gregperlinli.certvault.domain.exception.LoginException;
import com.gregperlinli.certvault.mapper.LoginRecordMapper;
import com.gregperlinli.certvault.utils.AuthUtils;
import jakarta.annotation.Resource;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.LocalDateTime;

/**
 * Makes sure the signed-in user is the one asking for a sensitive operation
 *
 * @author gregPerlinLi
 * @since 2026-12-25
 */
@Service
public class IdentityVerifier {

    /** Accounts without a password or passkey may add their first passkey this long after signing in */
    private static final Duration RECENT_LOGIN = Duration.ofMinutes(10);

    @Resource
    PasskeyService passkeyService;

    @Resource
    LoginRecordMapper loginRecordMapper;

    /**
     * Check the password or passkey
     *
     * @throws LoginException when it does not belong to the user
     */
    public void verify(User user, IdentityProof proof) {
        if ( proof != null && proof.usesPasskey() ) {
            passkeyService.confirm(user, proof.passkey());
        } else if ( proof == null || !AuthUtils.matchesPassword(proof.password(), user.getPassword()) ) {
            throw denied("Password validation failed.");
        }
    }

    /**
     * Like {@link #verify}, but an account that has neither a password nor a passkey only needs a recent sign-in
     */
    public void verifyForNewPasskey(User user, IdentityProof proof) {
        boolean hasPassword = user.getPassword() != null && !user.getPassword().isEmpty();
        if ( hasPassword || passkeyService.count(user.getId()) > 0 ) {
            verify(user, proof);
            return;
        }
        LoginRecord session = loginRecordMapper.selectOne(new QueryWrapper<LoginRecord>()
                .eq("uuid", SecurityUtils.currentSessionId()));
        if ( session == null || session.getLoginTime().isBefore(LocalDateTime.now().minus(RECENT_LOGIN)) ) {
            throw denied("Sign in again to add a passkey.");
        }
    }

    private static LoginException denied(String message) {
        return new LoginException(ResultStatusCodeConstant.FORBIDDEN.getResultCode(), message);
    }
}
