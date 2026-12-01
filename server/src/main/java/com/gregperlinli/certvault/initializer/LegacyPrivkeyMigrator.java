package com.gregperlinli.certvault.initializer;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.baomidou.mybatisplus.core.mapper.BaseMapper;
import com.gregperlinli.certvault.domain.entities.Ca;
import com.gregperlinli.certvault.domain.entities.Certificate;
import com.gregperlinli.certvault.mapper.CaMapper;
import com.gregperlinli.certvault.mapper.CertificateMapper;
import com.gregperlinli.certvault.utils.EncryptAndDecryptUtils;
import jakarta.annotation.Resource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Base64;
import java.util.List;
import java.util.function.Function;

/**
 * Legacy Private Key Migrator <br/>
 * (Re-encrypt CA and certificate private keys that were stored with the pre-3.0.0 built-in key)
 *
 * @author gregPerlinLi
 * @version 1.0.0
 * @className {@code LegacyPrivkeyMigrator}
 * @date 2026/12/1
 */
@Component
@Order(0)
public class LegacyPrivkeyMigrator implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(LegacyPrivkeyMigrator.class);

    @Resource
    CaMapper caMapper;

    @Resource
    CertificateMapper certificateMapper;

    @Override
    public void run(ApplicationArguments args) {
        int ca = migrate("ca", caMapper, Ca::getId, Ca::getPrivkey);
        int cert = migrate("certificate", certificateMapper, Certificate::getId, Certificate::getPrivkey);
        if ( ca + cert > 0 ) {
            log.info("Legacy Private Key Migrator: re-encrypted {} CA and {} certificate private key(s) with the configured key", ca, cert);
        }
    }

    private <T> int migrate(String table, BaseMapper<T> mapper, Function<T, Integer> id, Function<T, String> privkey) {
        List<T> rows = mapper.selectList(new QueryWrapper<T>()
                .select("id", "privkey")
                .isNotNull("privkey"));
        int migrated = 0;
        for (T row : rows) {
            String encrypted = privkey.apply(row);
            if ( !EncryptAndDecryptUtils.isLegacyEncrypted(encrypted) ) {
                continue;
            }
            try {
                String plain = EncryptAndDecryptUtils.decrypt(encrypted);
                if ( !isPemPrivateKey(plain) ) {
                    log.warn("Legacy Private Key Migrator: {} #{} decrypted to unexpected content, skipped", table, id.apply(row));
                    continue;
                }
                mapper.update(new UpdateWrapper<T>()
                        .eq("id", id.apply(row))
                        .set("privkey", EncryptAndDecryptUtils.encrypt(plain)));
                migrated++;
            } catch (Exception e) {
                log.warn("Legacy Private Key Migrator: failed to migrate {} #{}: {}", table, id.apply(row), e.getMessage());
            }
        }
        return migrated;
    }

    /**
     * Stored private keys are BASE64 encoded PEM
     */
    private static boolean isPemPrivateKey(String value) {
        try {
            String pem = new String(Base64.getDecoder().decode(value.trim()), StandardCharsets.UTF_8);
            return pem.startsWith("-----BEGIN") && pem.contains("PRIVATE KEY-----");
        } catch (IllegalArgumentException e) {
            return false;
        }
    }
}
