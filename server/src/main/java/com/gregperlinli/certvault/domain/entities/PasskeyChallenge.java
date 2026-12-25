package com.gregperlinli.certvault.domain.entities;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.AllArgsConstructor;
import lombok.Data;
import lombok.NoArgsConstructor;

import java.time.LocalDateTime;

/**
 * A passkey challenge that was answered, kept until it expires
 *
 * @author gregPerlinLi
 * @since 2026-12-25
 */
@Data
@AllArgsConstructor
@NoArgsConstructor
@TableName("passkey_challenge")
public class PasskeyChallenge {

    @TableId(value = "challenge_hash", type = IdType.INPUT)
    private String challengeHash;

    @TableField("expires_at")
    private LocalDateTime expiresAt;
}
