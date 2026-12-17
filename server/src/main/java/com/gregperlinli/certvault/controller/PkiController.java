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

import com.gregperlinli.certvault.domain.entities.CrlRow;
import com.gregperlinli.certvault.service.RevocationService;
import org.springframework.web.context.request.WebRequest;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.LocalDateTime;
import java.time.ZoneId;
import java.util.Base64;
import java.util.regex.Pattern;

/**
 * Public PKI repository: CA certificates referenced by the Authority Information Access extension, and CRLs
 * referenced by CRL Distribution Points. Only signed public data is served, never keys, so no authentication
 * is needed.
 *
 * @author gregPerlinLi
 * @since 2026-12-16
 */
@Tag(name = "PKI", description = "Public CA certificate and CRL repository (no authentication)")
@RestController
public class PkiController {

    private static final Pattern UUID = Pattern.compile("[0-9a-fA-F-]{36}");

    @Resource
    ICaService caService;

    @Resource
    RevocationService revocationService;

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

    @Operation(
            summary = "Download a CRL",
            description = "The current DER encoded CRL of a CA (application/pkix-crl), as linked from the CRL "
                    + "Distribution Points of certificates issued by this platform. Deleted CAs keep publishing."
    )
    @GetMapping(value = "/pki/crl/{uuid}.crl")
    public ResponseEntity<byte[]> crl(@Parameter(description = "CA UUID") @PathVariable String uuid,
                                      WebRequest request) {
        return crlResponse(uuid, request, false);
    }

    @Operation(
            summary = "Download a CRL (PEM)",
            description = "The same CRL PEM encoded, for nginx ssl_crl, Envoy, curl --crlfile and OpenSSL -CRLfile."
    )
    @GetMapping(value = "/pki/crl/{uuid}.pem")
    public ResponseEntity<byte[]> crlPem(@Parameter(description = "CA UUID") @PathVariable String uuid,
                                         WebRequest request) {
        return crlResponse(uuid, request, true);
    }

    private ResponseEntity<byte[]> crlResponse(String uuid, WebRequest request, boolean pem) {
        if ( !UUID.matcher(uuid).matches() ) {
            return ResponseEntity.notFound().build();
        }
        CrlRow crl = revocationService.crl(uuid);
        if ( crl == null ) {
            return ResponseEntity.notFound().build();
        }
        String etag = "\"" + crl.getEtag() + (pem ? "-pem" : "") + "\"";
        long lastModified = crl.getThisUpdate().atZone(ZoneId.systemDefault()).toInstant().toEpochMilli();
        // Clients may cache until shortly before the next update, at most an hour
        long ttl = Math.max(0, Math.min(3600,
                Duration.between(LocalDateTime.now(), crl.getNextUpdate()).getSeconds()));
        if ( request.checkNotModified(etag, lastModified) ) {
            return ResponseEntity.status(304).eTag(etag)
                    .cacheControl(CacheControl.maxAge(Duration.ofSeconds(ttl)).cachePublic()).build();
        }
        byte[] body = pem ? toPem(crl.getDer()) : crl.getDer();
        return ResponseEntity.ok()
                .contentType(MediaType.parseMediaType(pem ? "application/x-pem-file" : "application/pkix-crl"))
                .eTag(etag)
                .lastModified(lastModified)
                .cacheControl(CacheControl.maxAge(Duration.ofSeconds(ttl)).cachePublic())
                .header("Content-Disposition", "inline; filename=\"" + uuid + (pem ? ".pem" : ".crl") + "\"")
                .body(body);
    }

    private static byte[] toPem(byte[] der) {
        String b64 = Base64.getMimeEncoder(64, "\n".getBytes(StandardCharsets.US_ASCII)).encodeToString(der);
        return ("-----BEGIN X509 CRL-----\n" + b64 + "\n-----END X509 CRL-----\n").getBytes(StandardCharsets.US_ASCII);
    }
}
