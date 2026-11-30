package com.gregperlinli.certvault.domain.dto;

import io.swagger.v3.oas.annotations.media.Schema;
import lombok.*;

/**
 * Created API Token DTO
 *
 * @author gregPerlinLi
 * @since 2026-11-30
 */
@Schema(
        name = "Created API Token DTO",
        description = "Newly created API token; the token value is only returned once"
)
@AllArgsConstructor
@NoArgsConstructor
@Getter
@Setter
@Data
public class CreatedApiTokenDTO {

    @Schema(name = "token", description = "Token value, shown only once", example = "cvt_xxxxxxxx", requiredMode = Schema.RequiredMode.REQUIRED, type = "string")
    private String token;

    @Schema(name = "info", description = "Token information", requiredMode = Schema.RequiredMode.REQUIRED)
    private ApiTokenDTO info;
}
