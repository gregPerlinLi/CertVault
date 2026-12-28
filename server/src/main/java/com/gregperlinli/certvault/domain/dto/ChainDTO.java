package com.gregperlinli.certvault.domain.dto;

import com.gregperlinli.certvault.certificate.MobileConfig;
import com.gregperlinli.certvault.service.CaPathFinder;
import io.swagger.v3.oas.annotations.media.Schema;

import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.List;

/**
 * A certificate chain that can be exported
 *
 * @author gregPerlinLi
 * @since 2026-12-24
 */
@Schema(name = "Chain DTO", description = "A valid chain from a certificate to a root")
public record ChainDTO(
        @Schema(description = "UUID of the CA at the top, which devices have to trust; pass it as anchor") String anchor,
        @Schema(description = "Common name of that CA") String anchorName,
        @Schema(description = "Common names of the CAs, the issuing CA first") List<String> cas,
        @Schema(description = "Whether it contains a cross certificate") boolean cross,
        @Schema(description = "Whether it is exported when no anchor is given") boolean usual,
        @Schema(description = "When the first certificate in it expires") LocalDateTime notAfter) {

    public static ChainDTO of(CaPathFinder.Path path, String usualAnchor) {
        List<String> names = path.steps().stream().map(s -> MobileConfig.commonName(s.holder().getSubject())).toList();
        return new ChainDTO(path.anchor().ca().getUuid(), names.getLast(), names,
                path.steps().stream().anyMatch(CaPathFinder.Step::cross),
                path.anchor().ca().getUuid().equals(usualAnchor)
                        && path.steps().stream().noneMatch(CaPathFinder.Step::cross),
                LocalDateTime.ofInstant(path.notAfter().toInstant(), ZoneId.systemDefault()));
    }
}
