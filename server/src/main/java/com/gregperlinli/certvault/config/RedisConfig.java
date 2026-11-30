package com.gregperlinli.certvault.config;

import com.gregperlinli.certvault.domain.dto.UserProfileDTO;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.redis.connection.RedisConnectionFactory;
import org.springframework.data.redis.core.RedisTemplate;
import org.springframework.data.redis.serializer.JacksonJsonRedisSerializer;
import org.springframework.data.redis.serializer.StringRedisSerializer;
import tools.jackson.databind.json.JsonMapper;

/**
 * Redis Configuration
 *
 * @author gregPerlinLi
 * @version 1.0.0
 * @className {@code RedisConfig}
 * @date 2025/3/22 20:52
 */
@Configuration
public class RedisConfig {

    @Bean
    public RedisTemplate<String, UserProfileDTO> redisTemplate(RedisConnectionFactory redisConnectionFactory) {
        RedisTemplate<String, UserProfileDTO> template = new RedisTemplate<>();
        template.setConnectionFactory(redisConnectionFactory);

        JsonMapper mapper = JsonMapper.builder()
                .addModule(JacksonConfig.certVaultModule())
                .build();
        JacksonJsonRedisSerializer<UserProfileDTO> valueSerializer =
                new JacksonJsonRedisSerializer<>(mapper, UserProfileDTO.class);
        StringRedisSerializer stringSerializer = new StringRedisSerializer();

        template.setKeySerializer(stringSerializer);
        template.setHashKeySerializer(stringSerializer);
        template.setValueSerializer(valueSerializer);
        template.setHashValueSerializer(valueSerializer);
        template.afterPropertiesSet();
        return template;
    }

}
