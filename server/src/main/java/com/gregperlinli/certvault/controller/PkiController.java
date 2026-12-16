package com.gregperlinli.certvault.controller;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gregperlinli.certvault.domain.entities.Ca;
import com.gregperlinli.certvault.service.interfaces.ICaService;
import com.gregperlinli.certvault.utils.CertUtils;
import io.swagger.v3.oas.annotations.Operation;
import io.swagger.v3.oas.annotations.Parameter;
import io.swagger.v3.oas.annotations.tags.Tag;
import jakarta.annotation.Resource;
import org.springframework.http.CacheControl;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RestController;

import java.time.Duration;
import java.util.regex.Pattern;

/**
 * Public PKI repository: CA certificates referenced by the Authority Information Access extension.
 * Only certificates are served, never keys, so no authentication is needed.
 *
 * @author gregPerlinLi
 * @since 2026-12-16
 */
@Tag(name = "PKI", description = "Public CA certificate repository (no authentication)")
@RestController
public class PkiController {

    private static final Pattern UUID = Pattern.compile("[0-9a-fA-F-]{36}");

    @Resource
    ICaService caService;

    @Operation(
            summary = "Download a CA certificate",
            description = "DER encoded CA certificate (application/pkix-cert), as linked from the CA issuers "
                    + "field of certificates issued by this platform. Deleted CAs return 404."
    )
    @GetMapping(value = "/pki/ca/{uuid}.crt")
    public ResponseEntity<byte[]> caCertificate(@Parameter(description = "CA UUID") @PathVariable String uuid)
            throws Exception {
        if ( !UUID.matcher(uuid).matches() ) {
            return ResponseEntity.notFound().build();
        }
        Ca ca = caService.getOne(new QueryWrapper<Ca>().select("cert").eq("uuid", uuid).eq("deleted", false));
        if ( ca == null ) {
            return ResponseEntity.notFound().build();
        }
        byte[] der = CertUtils.parseCertificate(ca.getCert()).getEncoded();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType("application/pkix-cert"))
                .cacheControl(CacheControl.maxAge(Duration.ofHours(1)).cachePublic())
                .header("Content-Disposition", "inline; filename=\"" + uuid + ".crt\"")
                .body(der);
    }
}
