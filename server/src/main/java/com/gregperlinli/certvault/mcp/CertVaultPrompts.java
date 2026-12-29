package com.gregperlinli.certvault.mcp;

import java.util.List;
import java.util.Map;
import java.util.function.Function;

/**
 * Prompt templates offered to AI clients. They are written in English, which models follow best, and ask the
 * model to answer in the user's language.
 *
 * @author gregPerlinLi
 * @since 2026-12-22
 */
public final class CertVaultPrompts {

    private static final String LANGUAGE = "Reply in the language the user writes in.";

    /**
     * A prompt argument
     */
    public record Arg(String name, String description, boolean required) {
    }

    /**
     * A prompt template
     *
     * @param render arguments to the user message
     */
    public record Prompt(String name, String title, String description, List<Arg> args,
                         Function<Map<String, Object>, String> render) {
    }

    private CertVaultPrompts() {
    }

    public static List<Prompt> all() {
        return List.of(
                new Prompt("expiry_review", "Review expiring certificates",
                        "Find the SSL certificates that expire soon and plan their renewal.",
                        List.of(new Arg("days", "Look ahead this many days (default 30)", false)),
                        a -> """
                                Review my CertVault SSL certificates that expire within %s days.

                                1. Call list_expiring_certs with days=%s (and includeExpired=true, so expired ones are \
                                not missed).
                                2. For each certificate, say when it expires, which CA issued it and what it is used \
                                for (its comment and names; call get_ssl_cert when needed).
                                3. Propose a renewal plan, most urgent first: the validity to renew with (keep the \
                                current lifetime unless there is a reason not to) and whether to revoke the old \
                                version. Point out certificates whose CA expires before the proposed renewal would.
                                4. Do not renew anything yet. Ask me which ones to renew, then use renew_ssl_cert.

                                %s""".formatted(arg(a, "days", "30"), arg(a, "days", "30"), LANGUAGE)),
                new Prompt("deploy_cert", "Deploy a certificate",
                        "Step-by-step deployment of a CertVault certificate to a web server or platform.",
                        List.of(new Arg("target", "Where to deploy: nginx, apache, caddy, haproxy, traefik, "
                                        + "kubernetes, windows-iis, java-keystore, …", true),
                                new Arg("uuid", "Certificate UUID (default: ask, or pick with list_ssl_certs)", false)),
                        a -> """
                                Help me deploy a CertVault SSL certificate to %s.

                                1. %s
                                2. Call get_ssl_cert with includeChain=true to get the certificate and its chain. Check \
                                that it is valid now and that its names cover the host I will serve.
                                3. The private key is never sent through this connection. If you can run commands on the \
                                server, use the CertVault CLI (cvcli) there: `cvcli cert export <uuid> \
                                --out <directory>`; I approve it in the web UI and the key is written to a file, which \
                                you must not read. If cvcli is not installed, never install it on your own: ask me \
                                first and wait for my yes, and offer its skill for AI agents (`cvcli skill install`) \
                                in the same question. How to install it: \
                                https://github.com/gregPerlinLi/CertVaultCLI#install. I sign in with `cvcli login` \
                                myself. If I do not want the CLI and the token allows it, \
                                create_privkey_link gives me a one-time link to download it myself; otherwise tell me \
                                to export it from the CertVault web UI.
                                4. Give the exact files to create (certificate chain, key), where to put them, file \
                                permissions, and the configuration for %s, with modern TLS settings.
                                5. Explain how clients will trust it: the root CA must be installed on them (get_ca \
                                gives its PEM; CertVault also publishes Apple configuration profiles).
                                6. End with commands to check the deployment (e.g. openssl s_client).

                                %s""".formatted(arg(a, "target", "my server"),
                                a.get("uuid") == null || a.get("uuid").toString().isBlank()
                                        ? "Ask me which certificate to deploy, or find it with list_ssl_certs."
                                        : "The certificate is " + a.get("uuid") + ".",
                                arg(a, "target", "the server"), LANGUAGE)),
                new Prompt("diagnose_cert", "Diagnose a certificate problem",
                        "Explain a TLS or certificate error and fix it: incomplete chains, name mismatches, expiry, "
                                + "untrusted roots, algorithm support.",
                        List.of(new Arg("problem", "The error message or what goes wrong", false)),
                        a -> """
                                Help me diagnose a certificate problem.%s

                                1. If I have not given the certificate or chain yet, ask me to paste it (PEM), or the \
                                output of: openssl s_client -connect HOST:443 -servername HOST -showcerts
                                2. Decode what I give you with inspect_cert. Never ask me for private keys.
                                3. Check, and report clearly: validity dates, whether the names (SAN) cover the host, \
                                chain order and completeness, signatures, key usage and extended key usage, the \
                                algorithm and key size the client must support, and whether a CertVault CA issued it.
                                4. Explain the most likely cause in plain words, then the fix. When it is a CertVault \
                                certificate that needs replacing, offer to renew or reissue it.

                                %s""".formatted(a.get("problem") == null || a.get("problem").toString().isBlank() ? ""
                                : "\n\nWhat goes wrong: " + a.get("problem"), LANGUAGE)),
                new Prompt("issue_wizard", "Issue a certificate",
                        "Guided issuing of a new SSL certificate: choose the CA, names, algorithm and validity.",
                        List.of(new Arg("host", "Main host name of the certificate", false)),
                        a -> """
                                Help me issue a new SSL certificate from CertVault%s.

                                1. Call list_cas and help me choose a CA that is active and valid long enough. If there \
                                is none, tell me to ask an administrator to bind one to my account.
                                2. Collect the names: the common name and every subject alternative name (DNS names, \
                                IP addresses). Remind me that the common name must also be listed as a DNS name.
                                3. Propose a validity (browsers accept at most 398 days for public certificates; \
                                internal ones can be longer, but not beyond the CA) and a comment.
                                4. Summarise everything and wait for my confirmation, then call issue_ssl_cert.
                                5. Show the result, and how to get the private key (the one-time link, if any).

                                %s""".formatted(a.get("host") == null || a.get("host").toString().isBlank() ? ""
                                : " for " + a.get("host"), LANGUAGE)));
    }

    private static String arg(Map<String, Object> args, String name, String fallback) {
        Object v = args.get(name);
        return v == null || v.toString().isBlank() ? fallback : v.toString().strip();
    }
}
