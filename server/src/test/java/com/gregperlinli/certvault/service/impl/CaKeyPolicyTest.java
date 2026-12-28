package com.gregperlinli.certvault.service.impl;

import com.gregperlinli.certvault.domain.exception.ParamValidateException;
import org.junit.jupiter.api.Test;

import static org.junit.jupiter.api.Assertions.assertDoesNotThrow;
import static org.junit.jupiter.api.Assertions.assertThrows;

/**
 * New EC CAs may not use P-256
 *
 * @author gregPerlinLi
 */
class CaKeyPolicyTest {

    @Test
    void ecCaRequiresP384OrP521() {
        assertThrows(ParamValidateException.class, () -> CaServiceImpl.checkCaKey("EC", 256));
        assertThrows(ParamValidateException.class, () -> CaServiceImpl.checkCaKey("EC", null));
        assertDoesNotThrow(() -> CaServiceImpl.checkCaKey("EC", 384));
        assertDoesNotThrow(() -> CaServiceImpl.checkCaKey("EC", 521));
        assertDoesNotThrow(() -> CaServiceImpl.checkCaKey("RSA", 2048));
        assertDoesNotThrow(() -> CaServiceImpl.checkCaKey("Ed25519", 256));
    }
}
