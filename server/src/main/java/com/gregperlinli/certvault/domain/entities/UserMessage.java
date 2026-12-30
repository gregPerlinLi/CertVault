package com.gregperlinli.certvault.domain.entities;

import com.baomidou.mybatisplus.annotation.IdType;
import com.baomidou.mybatisplus.annotation.TableField;
import com.baomidou.mybatisplus.annotation.TableId;
import com.baomidou.mybatisplus.annotation.TableName;
import lombok.Data;
import lombok.experimental.Accessors;

import java.time.LocalDateTime;

/**
 * A message in the inbox of a user
 *
 * @author gregPerlinLi
 * @since 2026-12-30
 */
@Data
@Accessors(chain = true)
@TableName("user_message")
public class UserMessage {

    @TableId(value = "id", type = IdType.AUTO)
    private Long id;

    @TableField("uuid")
    private String uuid;

    @TableField("uid")
    private Integer uid;

    /** Name of a {@link com.gregperlinli.certvault.message.MessageKind} */
    @TableField("kind")
    private String kind;

    /** Request, certificate, CA, token or announcement it is about */
    @TableField("ref_id")
    private String refId;

    /** JSON object; the text is put together by the client in its language */
    @TableField("data")
    private String data;

    /** At most one message per user with the same key */
    @TableField("dedupe_key")
    private String dedupeKey;

    @TableField("created_at")
    private LocalDateTime createdAt;

    @TableField("read_at")
    private LocalDateTime readAt;
}
