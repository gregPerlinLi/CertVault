package com.gregperlinli.certvault.initializer;

import com.baomidou.mybatisplus.core.conditions.update.UpdateWrapper;
import com.gregperlinli.certvault.domain.entities.LoginRecord;
import com.gregperlinli.certvault.service.interfaces.ILoginRecordService;
import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gregperlinli.certvault.domain.entities.RefreshToken;
import com.gregperlinli.certvault.mapper.RefreshTokenMapper;
import jakarta.annotation.Resource;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.annotation.Order;
import org.springframework.stereotype.Component;

import java.time.LocalDateTime;
import java.util.Set;
import java.util.stream.Collectors;

/**
 * Login Record Offline Initializer <br/>
 * (Purge expired refresh tokens and set sessions without a usable refresh token offline)
 *
 * @author gregPerlinLi
 * @version 1.0.0
 * @className {@code SuperAdminInitializer}
 * @date 2025/3/23 15:51
 */
@Component
@Order
public class LoginRecordOfflineInitializer implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(LoginRecordOfflineInitializer.class);

    @Resource
    ILoginRecordService loginRecordService;

    @Resource
    RefreshTokenMapper refreshTokenMapper;

    @Override
    public void run(ApplicationArguments args) {
        LocalDateTime now = LocalDateTime.now();
        // Drop refresh tokens that can no longer be used
        int purged = refreshTokenMapper.delete(new QueryWrapper<RefreshToken>()
                .lt("expires_at", now.minusDays(1)));
        // A session is online as long as it has a usable refresh token
        Set<String> alive = refreshTokenMapper.selectList(new QueryWrapper<RefreshToken>()
                        .select("family")
                        .eq("revoked", false)
                        .isNull("used_at")
                        .gt("expires_at", now))
                .stream().map(RefreshToken::getFamily).collect(Collectors.toSet());
        UpdateWrapper<LoginRecord> wrapper = new UpdateWrapper<>();
        wrapper.eq("online", true);
        if ( !alive.isEmpty() ) {
            wrapper.notIn("uuid", alive);
        }
        wrapper.set("online", false);
        loginRecordService.update(wrapper);
        log.debug("Login Record Offline Initializer: purged {} expired refresh token(s), {} session(s) online", purged, alive.size());
    }
}
