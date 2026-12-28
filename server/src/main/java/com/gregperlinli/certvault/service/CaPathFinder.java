package com.gregperlinli.certvault.service;

import com.baomidou.mybatisplus.core.conditions.query.QueryWrapper;
import com.gregperlinli.certvault.certificate.CrlBuilder;
import com.gregperlinli.certvault.constant.ResultStatusCodeConstant;
import com.gregperlinli.certvault.domain.dto.ChainDTO;
import com.gregperlinli.certvault.domain.entities.Ca;
import com.gregperlinli.certvault.domain.entities.CaCertificate;
import com.gregperlinli.certvault.domain.entities.Revocation;
import com.gregperlinli.certvault.domain.exception.ParamValidateException;
import com.gregperlinli.certvault.mapper.CaCertificateMapper;
import com.gregperlinli.certvault.mapper.CaMapper;
import com.gregperlinli.certvault.mapper.RevocationMapper;
import com.gregperlinli.certvault.utils.CertUtils;
import lombok.extern.slf4j.Slf4j;
import org.bouncycastle.cert.X509CertificateHolder;
import org.springframework.stereotype.Component;

import java.io.ByteArrayInputStream;
import java.nio.charset.StandardCharsets;
import java.security.cert.CertPathValidator;
import java.security.cert.CertificateFactory;
import java.security.cert.PKIXParameters;
import java.security.cert.TrustAnchor;
import java.security.cert.X509Certificate;
import java.time.LocalDateTime;
import java.util.*;
import java.util.stream.Collectors;

/**
 * Certificate chains above a CA. The default chain follows the parents; cross-signed CAs have further chains ending
 * at other roots.
 *
 * @author gregPerlinLi
 * @since 2026-12-24
 */
@Slf4j
@Component
public class CaPathFinder {

    private static final int MAX_DEPTH = 8;
    private static final int MAX_PATHS = 32;
    /** CAs visited in one search; cross-signing can make the number of paths grow quickly */
    private static final int MAX_VISITS = 500;

    private final CaMapper caMapper;
    private final CaCertificateMapper certificateMapper;
    private final RevocationMapper revocationMapper;

    public CaPathFinder(CaMapper caMapper, CaCertificateMapper certificateMapper, RevocationMapper revocationMapper) {
        this.caMapper = caMapper;
        this.certificateMapper = certificateMapper;
        this.revocationMapper = revocationMapper;
    }

    /**
     * A CA in a chain, with the certificate that vouches for it there
     *
     * @param cert   as stored: Base64 of PEM
     * @param cross  signed by another CA than its usual issuer
     */
    public record Step(Ca ca, String cert, X509CertificateHolder holder, boolean cross) {
    }

    /** A chain from a CA (first) to the root clients have to trust (last) */
    public record Path(List<Step> steps) {

        public Step anchor() {
            return steps.getLast();
        }

        public Date notAfter() {
            return steps.stream().map(s -> s.holder().getNotAfter()).min(Comparator.naturalOrder()).orElseThrow();
        }

        /** Stored certificates in order, without the root unless asked for; anything but a root is always needed */
        public List<String> certs(boolean withRoot) {
            List<String> out = new ArrayList<>(steps.stream().map(Step::cert).toList());
            if ( !withRoot && CertUtils.isSelfSigned(anchor().holder()) ) {
                out.removeLast();
            }
            return out;
        }
    }

    private Ca load(String uuid) {
        return uuid == null || uuid.isEmpty() ? null : caMapper.selectOne(new QueryWrapper<Ca>()
                .select("uuid", "parent_ca", "cert", "comment", "owner").eq("uuid", uuid).eq("deleted", false));
    }

    private static Step step(Ca ca) throws Exception {
        return new Step(ca, ca.getCert(), CertUtils.parseCertificate(ca.getCert()), false);
    }

    /**
     * The chain along the parents, whatever its state. Empty when the CA does not exist.
     */
    public Optional<Path> defaultPath(String caUuid) throws Exception {
        List<Step> steps = new ArrayList<>();
        Set<String> seen = new HashSet<>();
        for ( Ca ca = load(caUuid); ca != null && seen.add(ca.getUuid()); ca = load(ca.getParentCa()) ) {
            steps.add(step(ca));
        }
        return steps.isEmpty() ? Optional.empty() : Optional.of(new Path(steps));
    }

    /**
     * Valid chains, at most one per root: the shortest, then the one lasting longest. The default chain's root first.
     *
     * @param leaf certificate issued by the CA that must be valid too, or null
     */
    public List<Path> paths(String caUuid, X509CertificateHolder leaf) throws Exception {
        Ca ca = load(caUuid);
        if ( ca == null ) {
            return List.of();
        }
        List<Path> all = new ArrayList<>();
        search(ca, new LinkedHashSet<>(Set.of(caUuid)), new ArrayList<>(), all, new int[]{MAX_VISITS});
        Map<String, Path> best = new LinkedHashMap<>();
        Comparator<Path> order = Comparator.<Path>comparingInt(p -> p.steps().size())
                .thenComparing(Path::notAfter, Comparator.reverseOrder());
        for ( Path p : all.stream().sorted(order).toList() ) {
            if ( !best.containsKey(p.anchor().ca().getUuid()) && valid(p, leaf) ) {
                best.put(p.anchor().ca().getUuid(), p);
            }
        }
        String usual = defaultPath(caUuid).map(p -> p.anchor().ca().getUuid()).orElse(null);
        return best.values().stream()
                .sorted(Comparator.comparing(p -> !p.anchor().ca().getUuid().equals(usual))).toList();
    }

    private void search(Ca ca, Set<String> visited, List<Step> below, List<Path> out, int[] budget) throws Exception {
        if ( below.size() >= MAX_DEPTH || out.size() >= MAX_PATHS || budget[0]-- <= 0 ) {
            return;
        }
        Step own = step(ca);
        Ca parent = load(ca.getParentCa());
        if ( parent == null ) {
            List<Step> steps = new ArrayList<>(below);
            steps.add(own);
            out.add(new Path(steps));
        } else if ( !revoked(ca.getUuid(), own.holder()) ) {
            climb(parent, own, visited, below, out, budget);
        }
        for ( CaCertificate c : certificateMapper.selectList(new QueryWrapper<CaCertificate>()
                .eq("ca_uuid", ca.getUuid()).eq("kind", CaCertificateService.CROSS).eq("published", true)
                .gt("not_after", LocalDateTime.now()).orderByDesc("not_after")) ) {
            Ca issuer = load(c.getIssuerUuid());
            X509CertificateHolder holder = CertUtils.parseCertificate(c.getCert());
            if ( issuer != null && !revoked(ca.getUuid(), holder) ) {
                climb(issuer, new Step(ca, c.getCert(), holder, true), visited, below, out, budget);
            }
        }
    }

    private void climb(Ca issuer, Step step, Set<String> visited, List<Step> below, List<Path> out, int[] budget)
            throws Exception {
        // Mutual cross-signing makes loops
        if ( !visited.add(issuer.getUuid()) ) {
            return;
        }
        below.add(step);
        search(issuer, visited, below, out, budget);
        below.removeLast();
        visited.remove(issuer.getUuid());
    }

    private boolean revoked(String caUuid, X509CertificateHolder cert) {
        return revocationMapper.exists(new QueryWrapper<Revocation>().eq("target_type", RevocationService.CA)
                .eq("target_uuid", caUuid).eq("serial_hex", CrlBuilder.hex(cert.getSerialNumber())));
    }

    /**
     * Whether a client trusting the anchor accepts the chain. Path lengths are checked here as well, because the
     * validator ignores those of the anchor and takes the last certificate for an end entity.
     */
    public static boolean valid(Path path, X509CertificateHolder leaf) {
        try {
            List<Step> steps = path.steps();
            if ( steps.getLast().holder().getNotAfter().before(new Date()) ) {
                return false;
            }
            for ( int i = 0; i < steps.size(); i++ ) {
                Integer pathLen = CertUtils.getPathLen(steps.get(i).holder());
                if ( pathLen != null && pathLen < i ) {
                    return false;
                }
            }
            List<X509Certificate> certs = new ArrayList<>();
            if ( leaf != null ) {
                certs.add(x509(leaf));
            }
            for ( Step s : steps.subList(0, steps.size() - 1) ) {
                certs.add(x509(s.holder()));
            }
            if ( certs.isEmpty() ) {
                return true;
            }
            PKIXParameters params = new PKIXParameters(Set.of(new TrustAnchor(x509(steps.getLast().holder()), null)));
            params.setRevocationEnabled(false);
            CertPathValidator.getInstance("PKIX")
                    .validate(CertificateFactory.getInstance("X.509").generateCertPath(certs), params);
            return true;
        } catch ( Exception e ) {
            log.debug("Chain not usable: {}", e.getMessage());
            return false;
        }
    }

    private static X509Certificate x509(X509CertificateHolder holder) throws Exception {
        return (X509Certificate) CertificateFactory.getInstance("X.509")
                .generateCertificate(new ByteArrayInputStream(holder.getEncoded()));
    }

    /**
     * A chain as stored in the database: Base64 of concatenated PEM. Always a single line of certificates, because
     * OpenSSL and GnuTLS may fail on several mixed ones.
     *
     * @param leaf   certificate below the CA, or null for the chain of the CA itself
     * @param anchor UUID of the root to end at, null for the default chain
     */
    public String export(String leaf, String caUuid, boolean withRoot, String anchor) throws Exception {
        List<String> certs = new ArrayList<>();
        if ( leaf != null ) {
            certs.add(leaf);
        }
        if ( anchor == null || anchor.isBlank() ) {
            defaultPath(caUuid).ifPresent(p -> certs.addAll(p.certs(withRoot)));
        } else {
            certs.addAll(paths(caUuid, leaf == null ? null : CertUtils.parseCertificate(leaf)).stream()
                    .filter(p -> p.anchor().ca().getUuid().equals(anchor)).findFirst()
                    .orElseThrow(() -> new ParamValidateException(ResultStatusCodeConstant.PAGE_NOT_FIND.getResultCode(),
                            "There is no valid chain to this root."))
                    .certs(withRoot));
        }
        String pem = certs.stream().map(c -> new String(Base64.getDecoder().decode(c), StandardCharsets.UTF_8))
                .collect(Collectors.joining("\n"));
        return Base64.getEncoder().encodeToString(pem.getBytes(StandardCharsets.UTF_8));
    }

    public List<ChainDTO> chains(String caUuid, String leaf) throws Exception {
        String usual = defaultPath(caUuid).map(p -> p.anchor().ca().getUuid()).orElse(null);
        return paths(caUuid, leaf == null ? null : CertUtils.parseCertificate(leaf)).stream()
                .map(p -> ChainDTO.of(p, usual)).toList();
    }

    /**
     * How many levels of CAs may still be issued below a CA, given the path lengths of its default chain
     */
    public int levelsBelow(String caUuid) throws Exception {
        int levels = Integer.MAX_VALUE;
        Set<String> seen = new HashSet<>();
        // Deleted parents still limit the certificates they signed
        for ( String next = caUuid; next != null && seen.add(next); ) {
            Ca ca = caMapper.selectOne(new QueryWrapper<Ca>().select("uuid", "parent_ca", "cert").eq("uuid", next));
            if ( ca == null ) {
                break;
            }
            Integer pathLen = CertUtils.getPathLen(CertUtils.parseCertificate(ca.getCert()));
            if ( pathLen != null ) {
                levels = Math.min(levels, pathLen - (seen.size() - 1));
            }
            next = ca.getParentCa();
        }
        return Math.max(levels, 0);
    }

    /**
     * How many levels of CAs exist below a CA
     */
    public int existingLevels(String caUuid) {
        Set<String> seen = new HashSet<>(Set.of(caUuid));
        Collection<String> level = List.of(caUuid);
        for ( int depth = 0; ; depth++ ) {
            level = caMapper.selectList(new QueryWrapper<Ca>().select("uuid").in("parent_ca", level).eq("deleted", false))
                    .stream().map(Ca::getUuid).filter(seen::add).toList();
            if ( level.isEmpty() ) {
                return depth;
            }
        }
    }
}
