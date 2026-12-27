package com.gregperlinli.certvault.controller;

import com.gregperlinli.certvault.config.properties.BrandingProperties;
import com.gregperlinli.certvault.constant.ResultStatusCodeConstant;
import com.gregperlinli.certvault.domain.vo.ResultVO;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * What this installation is called, and what it runs
 *
 * @author gregPerlinLi
 * @since 2026-12-27
 */
@Tag(name = "About", description = "Name, logo and version of this installation")
@RestController
public class AboutController {

    @Resource
    BrandingProperties branding;

    @Value("${spring.application.version:}")
    private String version;

    /**
     * @param logo https address or data URL, empty for the CertVault logo
     */
    public record Branding(String name, String logo) {
    }

    public record About(String version) {
    }

    @Operation(summary = "Get Branding", description = "Name and logo of this installation, for the sign-in page. Needs no sign-in.")
    @GetMapping("/api/v1/auth/branding")
    public ResultVO<Branding> branding() {
        return ok(new Branding(branding.getName(), branding.getLogo()));
    }

    @Operation(summary = "Get Version", description = "Version of the server, only for signed-in users")
    @GetMapping("/api/v1/user/about")
    public ResultVO<About> about() {
        return ok(new About(version));
    }

    private static <T> ResultVO<T> ok(T data) {
        return new ResultVO<>(ResultStatusCodeConstant.SUCCESS.getResultCode(), "Success", data);
    }
}
