# System Configuration Reference

> **[中文](Configuration_CN.md) | English**

---

This document provides comprehensive documentation of CertVault system configuration parameters, organized by functional modules.

## Changing settings in the web UI

Superadmins can change many of these settings under **System settings**, after confirming with their password or a passkey. Changes apply without a restart, within about 10 seconds on other replicas, and are recorded in the audit log.

- A value set in the web UI takes precedence over the environment variable and the Helm value. Changing the variable then has no effect until the setting is reset on that page.
- Available there: name and logo (`branding.*`), session lifetimes and history (`auth.jwt.access-token-ttl`, `auth.refresh-token.ttl`, `auth.session.retention-days`), `auth.passkey.*`, `audit.retention-days`, `audit.stdout`, `pki.*`, the MCP limits and link lifetime, and the OAuth lifetimes, DCR and CIMD settings.
- Sign-in providers (OIDC / OAuth2) are managed on the same page: add, change, disable and delete them, or read the endpoints from an issuer. Changing a provider from the environment or Helm replaces it until you go back. `ENABLE_OIDC=false` only turns off those of the environment. Client secrets are encrypted with `encrypt.rsa.key` and never shown again.
- Everything else is read at startup and stays in the environment: database, keys, `SERVER_BASE_URL`, CORS, cookies, and `MCP_ENABLED` / `OAUTH_SERVER_ENABLED`.
- If a setting locks everyone out, delete its row from the `system_setting` table; the environment value is back within about 10 seconds.

## 1. Basic Configuration

| Parameter                 | Type    | Required | Example Value   | Environment Variable     | Description                  |
|---------------------------|---------|----------|-----------------|--------------------------|------------------------------|
| `spring.application.name` | String  | Yes      | `CertVault`     | None                     | Spring Boot application name |
| `spring.profiles.active`  | String  | Yes      | `prod`/`dev`    | `SPRING_PROFILES_ACTIVE` | Active environment profile   |
| `server.port`             | Integer | No       | `1888`          | `SPRING_SERVER_PORT`     | Service listening port       |

## 2. Database Configuration

### 2.1 MySQL Configuration

| Parameter                             | Type     | Required | Example Value                           | Environment Variable         | Description             |
|---------------------------------------|----------|----------|-----------------------------------------|------------------------------|-------------------------|
| `spring.datasource.driver-class-name` | String   | Yes      | `com.mysql.cj.jdbc.Driver`              | `SPRING_DATASOURCE_DRIVER`   | Database driver class   |
| `spring.datasource.url`               | JDBC URL | Yes      | `jdbc:mysql://localhost:3306/certvault` | `SPRING_DATASOURCE_URL`      | Database connection URL |
| `spring.datasource.username`          | String   | Yes      | `certvault`                             | `SPRING_DATASOURCE_USERNAME` | Database username       |
| `spring.datasource.password`          | String   | Yes      | `your-mysql-password`                   | `SPRING_DATASOURCE_PASSWORD` | Database password       |
| `DATABASE_TYPE` (selects `spring.flyway.locations`) | String | Yes | `mysql` | `DATABASE_TYPE` | Database type: `mysql` or `postgresql` |

### 2.2 PostgreSQL Configuration

| Parameter                             | Type     | Required | Example Value                                | Environment Variable         | Description             |
|---------------------------------------|----------|----------|----------------------------------------------|------------------------------|-------------------------|
| `spring.datasource.driver-class-name` | String   | Yes      | `org.postgresql.Driver`                      | `SPRING_DATASOURCE_DRIVER`   | Database driver class   |
| `spring.datasource.url`               | JDBC URL | Yes      | `jdbc:postgresql://localhost:5432/certvault` | `SPRING_DATASOURCE_URL`      | Database connection URL |
| `spring.datasource.username`          | String   | Yes      | `certvault`                                  | `SPRING_DATASOURCE_USERNAME` | Database username       |
| `spring.datasource.password`          | String   | Yes      | `your-postgresql-password`                   | `SPRING_DATASOURCE_PASSWORD` | Database password       |
| `DATABASE_TYPE` (selects `spring.flyway.locations`) | String | Yes | `postgresql` | `DATABASE_TYPE` | Database type: `mysql` or `postgresql` |

### 2.3 Database Migrations

The schema is managed by [Flyway](https://documentation.red-gate.com/fd). Versioned SQL migrations live in
`server/src/main/resources/db/migration/<mysql|postgresql|h2>/` and run automatically on startup; applied versions
are recorded in the `flyway_schema_history` table.

- **New database**: every migration runs from `V1__baseline.sql`.
- **Database created by CertVault 3.2.x or earlier** (no `flyway_schema_history` table): it is baselined at V1 on
  first start, then `V2`/`V3` create any tables and add any columns that older releases left out. No manual step
  is needed. Back up the database before upgrading, as with any upgrade.
- **Several replicas**: Flyway takes a database lock, so only one replica migrates while the others wait.
- The database user needs permission to create and alter tables (and, on MySQL, to create a temporary stored
  procedure used by `V3`).

| Parameter                         | Default | Description |
|-----------------------------------|---------|-------------|
| `spring.flyway.baseline-on-migrate` | `true`  | Adopt existing databases that have no history table |
| `spring.flyway.clean-disabled`      | `true`  | `flyway clean` (drops everything) is never allowed |
| `spring.flyway.validate-on-migrate` | `true`  | Refuse to start if an applied migration was changed |

## 3. Security Configuration

### 3.1 OIDC Authentication

| Parameter                                                                           | Type    | Required    | Example Value                                           | Environment Variable | Description                            |
|-------------------------------------------------------------------------------------|---------|-------------|---------------------------------------------------------|----------------------|----------------------------------------|
| `spring.security.oauth2.client.registration.{oidc-id}.client-id`                    | String  | Conditional | `cert-vault`                                            | None                 | OAuth2 client ID                       |
| `spring.security.oauth2.client.registration.{oidc-id}.client-secret`                | String  | Conditional | `changeme`                                              | None                 | OAuth2 client secret                   |
| `spring.security.oauth2.client.registration.{oidc-id}.scope`                        | List    | No          | `openid,email,profile`                                  | None                 | Authorization scopes (comma-separated) |
| `spring.security.oauth2.client.registration.{oidc-id}.redirect-uri`                 | URI     | Conditional | `http://127.0.0.1:1888/api/v1/auth/oauth/callback/oidc` | None                 | OAuth callback URL                     |
| `spring.security.oauth2.client.registration.{oidc-id}.authorization-grant-type`     | String  | No          | `authorization_code`                                    | None                 | Authorization grant type               |
| `spring.security.oauth2.client.registration.{oidc-id}.client-authentication-method` | String  | No          | `client_secret_basic`                                   | None                 | Client authentication method           |
| `spring.security.oauth2.client.provider.{oidc-id}.token-uri`                        | URI     | Conditional | `https://127.0.0.1:8443/...`                            | None                 | Token endpoint                         |
| `spring.security.oauth2.client.provider.{oidc-id}.authorization-uri`                | URI     | Conditional | `https://127.0.0.1:8443/...`                            | None                 | Authorization endpoint                 |
| `spring.security.oauth2.client.provider.{oidc-id}.user-info-uri`                    | URI     | Conditional | `https://127.0.0.1:8443/...`                            | None                 | User info endpoint                     |
| `spring.security.oauth2.client.provider.{oidc-id}.jwk-set-uri`                      | URI     | Conditional | `https://127.0.0.1:8443/...`                            | None                 | JWK set endpoint                       |
| `spring.security.oauth2.client.provider.{oidc-id}.user-name-attribute`              | String  | No          | `preferred_username`                                    | None                 | Username attribute (defaults to `sub` for OIDC, `id` for OAuth2) |
| `oidc.enabled`                                                                      | Boolean | No          | `true`                                                  | `ENABLE_OIDC`        | Enable OIDC authentication             |
| `oidc.providers.{oidc-id}.name`                                                     | String  | No          | `OpenID Connect`                                        | None                 | Authentication provider name           |
| `oidc.providers.{oidc-id}.logo`                                                     | URI     | No          | `https://cdn.jsdelivr.net/...`                          | None                 | Provider logo URL                      |

### 3.2 Key Configuration

The RSA key pair is used to encrypt sensitive data (such as certificate private keys) at rest.

| Parameter                     | Type | Required | Example Value                                             | Environment Variable     | Description                                                                                              |
|-------------------------------|------|----------|-----------------------------------------------------------|--------------------------|----------------------------------------------------------------------------------------------------------|
| `encrypt.rsa.key.private-key` | PEM  | Yes      | `MIICdwIBADANBgkqhkiG9w0BAQEFAASCAmEwggJdAgEAAoGBAKeP...` | `SPRING_RSA_PRIVATE_KEY` | RSA private key: PEM (PKCS#1 `BEGIN RSA PRIVATE KEY` or PKCS#8), Base64 of a PEM file, or Base64 DER     |
| `encrypt.rsa.key.public-key`  | PEM  | No       | `MIGfMA0GCSqGSIb3DQEBAQUAA4GNADCBiQKBgQCnj...`            | `SPRING_RSA_PUBLIC_KEY`  | Matching RSA public key. Derived from the private key when omitted                                       |

> **Warning:** back up the RSA encryption private key. If it is lost or replaced, stored private keys can no longer be decrypted.
>
> With the Helm chart, leaving `encrypt.rsa.key.*` empty (or `changeme`) makes the chart generate the key at install time. See [Helm-managed keys](#36-helm-managed-keys).

### 3.3 Authentication

The web UI signs in with a short-lived JWT access token (sent as `Authorization: Bearer`) and a rotating refresh token stored in an HttpOnly cookie. The CLI and automation use personal API tokens (`cvt_...`) created under *Account → API & integrations*.

API tokens have two levels of permissions:

- **Scopes** (first level): `read` (GET requests), `write` (modifying requests) and `admin` (use the owner's admin or superadmin role).
- **Permissions** (second level, optional) narrow a scope down. A scope without any of its permissions keeps all of them; selecting some limits the token to those. For example `read` + `write` with only `ssl:issue` and `ssl:renew` can read everything but only issue and renew SSL certificates.

| Scope | Permissions |
|-------|-------------|
| `read` | `profile:read`, `ssl:read`, `ca:read`, `audit:read`, `mcp` |
| `write` | `ssl:issue`, `ssl:renew`, `ssl:comment`, `ssl:revoke`, `ssl:delete`, `ssl:privkey`, `ssl:privkey:unattended`, `tools` |
| `admin` | `ca:view`, `ca:manage`, `ca:revoke`, `ca:privkey`, `ca:cross`, `binding` (admins); `users:manage`, `sessions:manage`, `audit:all` (superadmins) |

Private key exports (`ssl:privkey`, `ca:privkey`), cross-signing (`ca:cross`) and `mcp` (connecting AI clients, see [MCP](MCP.md)) are never included in a whole scope: they must be selected explicitly, and they only add to the token without narrowing it. Once a token is narrowed, APIs not covered by any permission are refused. A denied request returns 403 naming the missing permission. `GET /api/v1/user/token/permissions` lists the permissions. Tokens created before 3.5.0 have no permissions and keep their behaviour, except that exporting private keys now needs a new token with `ssl:privkey` or `ca:privkey`.

`ssl:privkey` still asks for a confirmation on every export: the account password, or an approval under *CLI requests* in the web UI, which the CertVault CLI uses. `ssl:privkey:unattended` is for CI and scheduled jobs and exports without either, but only the certificates the token's owner owns, also for admins. It is limited to API tokens that expire within one year; creating, extending or rotating such a token needs the password or a passkey. Every export is audited.

Tokens can be changed after they are created, from *Account → API & integrations* or the API (both need an interactive login, not an API token):

- **Expiry**: 7, 30 or 90 days, 1 year, never, or an exact date and time (`expiresAt`, at most 3650 days ahead).
- **Edit** (`PATCH /api/v1/user/token/{uuid}`): name, scopes and permissions, and expiry. The value stays the same, and new permissions apply to the next request.
- **Rotate** (`POST /api/v1/user/token/{uuid}/rotate`): a new value, shown once; the old one stops working immediately. Name and permissions are kept, and the expiry restarts with the token's original duration unless a new one is chosen. Expired tokens can be rotated back into use; revoked tokens cannot be edited or rotated.

Edits and rotations are audited as `TOKEN_UPDATE` and `TOKEN_ROTATE`.

| Parameter                              | Type     | Required | Default      | Environment Variable             | Description                                                                                   |
|----------------------------------------|----------|----------|--------------|----------------------------------|-----------------------------------------------------------------------------------------------|
| `auth.jwt.private-key`                 | PEM      | Recommended | None      | `AUTH_JWT_PRIVATE_KEY`           | RSA private key that signs access tokens: PEM (PKCS#1 or PKCS#8), Base64 of a PEM file, or Base64 DER |
| `auth.jwt.public-key`                  | PEM      | No       | None         | `AUTH_JWT_PUBLIC_KEY`            | Matching RSA public key. Derived from the private key when omitted                            |
| `auth.jwt.issuer`                      | String   | No       | `certvault`  | `AUTH_JWT_ISSUER`                | Access token issuer                                                                           |
| `auth.jwt.access-token-ttl`            | Duration | No       | `15m`        | `AUTH_ACCESS_TOKEN_TTL`          | Access token lifetime                                                                         |
| `auth.refresh-token.ttl`               | Duration | No       | `7d`         | `AUTH_REFRESH_TOKEN_TTL`         | Refresh token lifetime (how long a login session lasts without activity)                     |
| `auth.refresh-token.cookie-name`       | String   | No       | `CV_REFRESH` | `AUTH_REFRESH_COOKIE_NAME`       | Refresh token cookie name                                                                     |
| `auth.refresh-token.cookie-secure`     | Boolean  | No       | `true`       | `AUTH_REFRESH_COOKIE_SECURE`     | Only send the cookie over HTTPS. Set to `false` when serving over plain HTTP                  |
| `auth.refresh-token.cookie-same-site`  | String   | No       | `Strict`     | `AUTH_REFRESH_COOKIE_SAME_SITE`  | SameSite attribute of the cookie                                                              |
| `auth.session.retention-days`          | Integer  | No       | `90`         | `AUTH_SESSION_RETENTION_DAYS`    | Days to keep records of ended login sessions, counted from sign-in. `0` keeps them forever. Active sessions are never deleted |
| `auth.passkey.enabled` | Boolean | No | `true` | `AUTH_PASSKEY_ENABLED` | Let users sign in and confirm sensitive operations with passkeys, see below |
| `auth.passkey.rp-id` | String | No | Host of `SERVER_BASE_URL` | `AUTH_PASSKEY_RP_ID` | Domain passkeys belong to. Changing it makes all existing passkeys unusable |
| `auth.passkey.rp-name` | String | No | `CertVault` | `AUTH_PASSKEY_RP_NAME` | Name shown by the browser |
| `auth.passkey.origins` | List | No | `SERVER_BASE_URL` | `AUTH_PASSKEY_ORIGINS` | Comma separated web origins passkeys may be used on |
| `auth.oauth-success-redirect`          | URI      | No       | `/`          | `AUTH_OAUTH_SUCCESS_REDIRECT`    | Where the browser is sent after an OIDC login                                                 |
| `auth.cors.allowed-origins`            | List     | No       | Empty        | `AUTH_CORS_ALLOWED_ORIGINS`      | Comma separated origins allowed to call the API cross-origin. Empty disables CORS             |

> **Note:** when no JWT private key is configured, a temporary key is generated at startup. Everyone is signed out on every restart, and multiple replicas cannot verify each other's tokens. Generate a dedicated key (do not reuse the `encrypt.rsa.key` key):
>
> ```bash
> openssl genpkey -algorithm RSA -out jwt.key -pkeyopt rsa_keygen_bits:2048
> ```
>
> Only the private key is required; the public key is derived from it. If you still want to set `AUTH_JWT_PUBLIC_KEY`, export it with `openssl rsa -in jwt.key -pubout -out jwt.pub`.

#### Passkeys

Users add passkeys on the **Profile** page. A passkey signs them in without a password, and replaces the account password when exporting private keys, cross-signing CAs or changing the password. Fingerprints and faces stay on the device; the server only stores a public key.

- Browsers only allow passkeys on `https` addresses with a host name (`http://localhost` works for development). With an IP address or plain `http`, they are turned off and the log says why.
- Passkeys belong to a domain. If `SERVER_BASE_URL` moves to another domain, users have to add new ones, so make sure they can still sign in with a password or OIDC. To use subdomains later, set `AUTH_PASSKEY_RP_ID` to the parent domain from the start.
- A user who lost a device can remove its passkey after signing in another way. Superadmins can remove all passkeys of a user when resetting the password.
- API tokens and OAuth applications cannot use passkeys. Operations needing confirmation still take the account password there.

### 3.4 MCP (AI clients)

The MCP endpoint (`/mcp`) lets AI clients use CertVault with an API token that has the `mcp` permission. It is off by default. See [MCP](MCP.md) for the tools, client setup and security notes.

| Parameter | Type | Required | Default | Environment Variable | Description |
|---|---|---|---|---|---|
| `mcp.enabled` | Boolean | No | `false` | `MCP_ENABLED` | Serve the MCP endpoint at `/mcp` |
| `mcp.protocol` | String | No | `stateless` | `MCP_PROTOCOL` | `stateless` (MCP 2025 revisions) or `modern` (2026-07-28 revision) |
| `mcp.rate-limit-per-minute` | Integer | No | `60` | `MCP_RATE_LIMIT_PER_MINUTE` | MCP requests per API token and minute on each replica, `0` for unlimited |
| `mcp.issue-rate-limit-per-minute` | Integer | No | `10` | `MCP_ISSUE_RATE_LIMIT_PER_MINUTE` | Certificates issued or renewed through MCP per token and minute on each replica |
| `mcp.privkey-link-ttl` | Duration | No | `10m` | `MCP_PRIVKEY_LINK_TTL` | Lifetime of one-time private key download links (1s to 1d) |
| `mcp.request-state-secret` | String | `modern` with replicas | Empty | `MCP_REQUEST_STATE_SECRET` | Seals multi round-trip state of the modern protocol: at least 32 bytes, the same on every replica |

With Helm: `mcp.enabled`, `mcp.protocol`, `mcp.rateLimitPerMinute`, `mcp.issueRateLimitPerMinute`, `mcp.privkeyLinkTtl`, `mcp.requestStateSecret` (stored in the Secret).

### 3.5 OAuth server (AI clients and CLI)

Lets AI clients and the CertVault CLI sign in through the browser instead of using API tokens. It is off by default. This is separate from the OIDC login, where CertVault itself is the client. See [MCP](MCP.md#sign-in-with-oauth) for the reverse proxy paths and client setup.

| Parameter | Type | Required | Default | Environment Variable | Description |
|---|---|---|---|---|---|
| `oauth-server.enabled` | Boolean | No | `false` | `OAUTH_SERVER_ENABLED` | Serve the OAuth 2.1 authorization server at `/oauth/*`; needs an https `SERVER_BASE_URL` without a path |
| `oauth-server.access-token-ttl` | Duration | No | `1h` | `OAUTH_ACCESS_TOKEN_TTL` | Lifetime of access tokens |
| `oauth-server.refresh-token-ttl` | Duration | No | `30d` | `OAUTH_REFRESH_TOKEN_TTL` | An application unused for this long has to be authorized again |
| `oauth-server.cimd.enabled` | Boolean | No | `true` | `OAUTH_CIMD_ENABLED` | Accept clients identified by an https URL, which the server fetches (needs outbound access) |
| `oauth-server.cimd.allowed-hosts` | List | No | Empty | `OAUTH_CIMD_ALLOWED_HOSTS` | Comma separated hosts these documents may come from, `*.example.com` for subdomains; empty for any public host |
| `oauth-server.dcr.enabled` | Boolean | No | `true` | `OAUTH_DCR_ENABLED` | Let clients register themselves (Dynamic Client Registration) |

With Helm: `oauthServer.enabled`, `oauthServer.accessTokenTtl`, `oauthServer.refreshTokenTtl`, `oauthServer.cimd.enabled`, `oauthServer.cimd.allowedHosts`, `oauthServer.dcr.enabled`.

### 3.6 Helm-managed keys

When deploying with the Helm chart, the RSA encryption key (`encrypt.rsa.key.*`) and the JWT signing key (`auth.jwt.*`) can be left empty (or `changeme`). The chart then generates them at install time and stores them in a Secret named `<release fullname>-keys`. The Secret is annotated `helm.sh/resource-policy: keep`, so it survives `helm uninstall`, and it is reused on every upgrade.

Keep that Secret and back it up. Losing the RSA encryption key means stored private keys cannot be decrypted. Outside Helm (Docker or JAR), the RSA encryption private key must be configured; the JWT key stays optional (a temporary key is generated when it is missing).

## 4. Additional Configuration

### 4.1 GeoIP Configuration

| Parameter         | Type      | Required    | Example Value         | Environment Variable | Description         |
|-------------------|-----------|-------------|-----------------------|----------------------|---------------------|
| `geoip.type`      | String    | No          | `ip-api.com`/`mmdb`   | `GEOIP_TYPE`         | IP geolocation type |
| `geoip.file-path` | File Path | Conditional | `/GeoLite2-City.mmdb` | `GEOIP_FILE_PATH`    | GeoIP database path |

### 4.2 Logging Configuration

| Parameter                                  | Type   | Required | Example Value                 | Environment Variable                              | Description                |
|--------------------------------------------|--------|----------|-------------------------------|---------------------------------------------------|----------------------------|
| `logging.level.com.gregperlinli.certvault` | String | No       | `debug`/`info`/`warn`/`error` | `SPRING_LOGGING_LEVEL_COM_GREGPERLINLI_CERTVAULT` | Module-specific log level  |
| `logging.level.org.springframework`        | String | No       | `debug`/`info`/`warn`/`error` | `SPRING_LOGGING_LEVEL_ORG_SPRINGFRAMEWORK`        | Spring framework log level |

### 4.3 Name and Logo

| Parameter | Type | Required | Default | Environment Variable | Description |
|---|---|---|---|---|---|
| `branding.name` | String | No | `CertVault` | `BRANDING_NAME` | Name on the sign-in page, in the sidebar and in the browser tab, up to 40 characters |
| `branding.logo` | String | No | Empty | `BRANDING_LOGO` | An https address or a data URL (`data:image/…;base64,…`). Empty: the CertVault logo. Square images fit best |

With the Helm chart these are `branding.name` and `branding.logo`. An image can be uploaded under **System settings**, up to 40 KB. The name in the browser's passkey prompts is a separate setting, `auth.passkey.rp-name`.

### 4.4 PKI Extensions and Revocation

| Parameter          | Type     | Required | Example Value                | Environment Variable | Description |
|--------------------|----------|----------|------------------------------|----------------------|-------------|
| `pki.base-url`     | URL      | No       | `https://certvault.example.com` | `PKI_BASE_URL`    | Base of the CA Issuers link (AIA) in issued certificates; defaults to `SERVER_BASE_URL`, empty omits AIA |
| `pki.policy-oids`  | String   | No       | `2.23.140.1.2.2`             | `PKI_POLICY_OIDS`    | Certificate policy OIDs of SSL certificates, comma separated |
| `pki.cps-url`      | URL      | No       | `https://example.com/cps`    | `PKI_CPS_URL`        | CPS URL added as a policy qualifier |
| `pki.crl-base-url` | URL      | No       | `http://pki.example.com`     | `PKI_CRL_BASE_URL`   | Base of the CRL Distribution Point written into intermediate CA and SSL certificates. Empty: no CDP is written, CRLs are still published |
| `pki.crl-validity` | Duration | No       | `7d`                         | `PKI_CRL_VALIDITY`   | Validity (nextUpdate) of each CRL |
| `pki.profile-identifier` | String | No | `cn.edu.gdut.nic.certvault` | `PKI_PROFILE_IDENTIFIER` | Reverse-DNS prefix of Apple configuration profiles. Empty: the reversed host of `SERVER_BASE_URL` (`https://cv.example.com` gives `com.example.cv`), or `com.certvault` for an IP address |

With the Helm chart these are `pki.baseUrl`, `pki.policyOids`, `pki.cpsUrl`, `pki.crlBaseUrl`, `pki.crlValidity` and `pki.profileIdentifier` in `values.yaml`.

#### Apple configuration profiles

The export dialog offers `.mobileconfig` profiles for iPhone, iPad and Mac:

- **Trust a CA**: `GET /pki/ca/{caUuid}.mobileconfig` (public) installs the CA and every CA above it. The dialog shows a QR code of this link. After installing, turn on full trust in **Settings > General > About > Certificate Trust Settings**; manually installed roots are not trusted for TLS until then.
- **Client certificate**: an SSL certificate with its private key (PKCS#12, optionally with its CA chain), for mTLS. It needs the account password and is audited as `SSL_PRIVKEY_EXPORT`. The key password is asked for on the device and never written into the profile.

Apple devices do not support Ed25519: iOS installs such a certificate but only shows the OID `1.3.101.112` and cannot use it for TLS, and macOS refuses to import it. Profiles for Ed25519 chains are therefore refused (HTTP 422); use RSA or EC CAs for anything Apple devices must trust. The private key in a client certificate profile is protected like `openssl pkcs12 -legacy` (3DES key, SHA-1 MAC), the only format the macOS keychain imports, so choose a strong password. On a Mac, approve the profile in **System Settings > General > Device Management**, and if a browser still does not trust the CA, set it to **Always Trust** in Keychain Access.

Profiles are unsigned and show as "Not Verified". Their identifier is `<prefix>.ca.<uuid>` or `<prefix>.ssl.<uuid>`, so installing a newer one replaces the old one. Keep `pki.profile-identifier` stable once users have installed profiles.

#### Certificate revocation (CRL)

SSL certificates and intermediate CAs can be revoked from the certificate list. Each CA publishes a full CRL signed with its own key, without authentication:

- `GET /pki/crl/{caUuid}.crl`: DER (`application/pkix-crl`), the address written into certificates
- `GET /pki/crl/{caUuid}.pem`: PEM, for nginx, Envoy, curl and OpenSSL

A CRL is re-signed right after every revocation, and an hourly job re-signs it once less than half of its validity remains, so it never lapses while the service runs. Responses carry `ETag`/`Last-Modified` and `Cache-Control: max-age` up to one hour. Deleted CAs keep publishing. Root CAs cannot be revoked and carry no CDP. The health indicator `/actuator/health/crl` (management port) reports DOWN when a CRL expires within 24 hours.

Revocation rules:

- Reasons: unspecified, keyCompromise, affiliationChanged, superseded, cessationOfOperation, privilegeWithdrawn (administrators only); cACompromise for CAs.
- Renewal keeps the key, so keyCompromise revokes every version of the certificate; other reasons can opt in with `allVersions`.
- Revoking an intermediate CA puts all its versions on the parent's CRL and disables it. Certificates it issued are not revoked one by one: clients that check the whole chain reject them anyway.
- Deleting an unexpired SSL certificate offers to revoke it (cessationOfOperation). Renewal can revoke the replaced version (superseded).

`PKI_CRL_BASE_URL` stays in every certificate until it expires: choose a stable host name, and serve it over plain **http** without redirecting to https. Clients fetch CRLs without trusting any TLS certificate yet, and a redirect or TLS failure makes revocation checks fail. Certificates issued before it is set get the CDP at their next renewal.

Using the CRL on the relying side:

```nginx
# nginx: client certificate (mTLS) revocation; refresh the file before nextUpdate
ssl_client_certificate /etc/nginx/ca-chain.pem;
ssl_verify_client on;
ssl_crl /etc/nginx/crl.pem;   # all CRLs of the chain, concatenated PEM
```

```shell
curl -o crl.pem https://certvault.example.com/pki/crl/<issuing-ca-uuid>.pem
curl -s https://certvault.example.com/pki/crl/<root-ca-uuid>.pem >> crl.pem
openssl verify -crl_check_all -CAfile root.pem -untrusted intermediate.pem -CRLfile crl.pem server.pem
```

Envoy takes the same concatenated PEM in `common_tls_context.validation_context.crl`.

## Configuration Examples

```yaml
# application.yml Example
spring:
  application:
    name: CertVault
  profiles:
    active: prod
  datasource:
    url: jdbc:postgresql://localhost:5432/certvault
    username: certvault
    password: securepassword

# OIDC Configuration Example
spring:
  security:
    oauth2:
      client:
        registration:
          oidc:
            client-id: cert-vault
            client-secret: changeme
            scope: openid,email,profile
            redirect-uri: "${SERVER_BASE_URL:http://127.0.0.1:1888}/api/v1/auth/oauth/callback/oidc"
            authorization-grant-type: authorization_code
            client-authentication-method: client_secret_basic
        provider:
          oidc:
            token-uri: "https://127.0.0.1:8443/realms/cert-vault/protocol/openid-connect/token"
            authorization-uri: "https://127.0.0.1:8443/realms/cert-vault/protocol/openid-connect/auth"
            user-info-uri: "https://127.0.0.1:8443/realms/cert-vault/protocol/openid-connect/userinfo"
            jwk-set-uri: "https://127.0.0.1:8443/realms/cert-vault/protocol/openid-connect/certs"
            user-name-attribute: preferred_username

oidc:
  enabled: true
  providers:
    oidc:
      name: "OpenID Connect"
      logo: "https://cdn.jsdelivr.net/gh/gregperlinli/certvault-frontend@v1.0.0/src/assets/logo.png"
```