# System Configuration Reference

> **[中文](Configuration_CN.md) | English**

---

This document provides comprehensive documentation of CertVault system configuration parameters, organized by functional modules.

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
> With the Helm chart, leaving `encrypt.rsa.key.*` empty (or `changeme`) makes the chart generate the key at install time. See [Helm-managed keys](#34-helm-managed-keys).

### 3.3 Authentication

The web UI signs in with a short-lived JWT access token (sent as `Authorization: Bearer`) and a rotating refresh token stored in an HttpOnly cookie. The CLI and automation use personal API tokens (`cvt_...`) created under *Account → Security*.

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
| `auth.oauth-success-redirect`          | URI      | No       | `/`          | `AUTH_OAUTH_SUCCESS_REDIRECT`    | Where the browser is sent after an OIDC login                                                 |
| `auth.cors.allowed-origins`            | List     | No       | Empty        | `AUTH_CORS_ALLOWED_ORIGINS`      | Comma separated origins allowed to call the API cross-origin. Empty disables CORS             |

> **Note:** when no JWT private key is configured, a temporary key is generated at startup. Everyone is signed out on every restart, and multiple replicas cannot verify each other's tokens. Generate a dedicated key (do not reuse the `encrypt.rsa.key` key):
>
> ```bash
> openssl genpkey -algorithm RSA -out jwt.key -pkeyopt rsa_keygen_bits:2048
> ```
>
> Only the private key is required; the public key is derived from it. If you still want to set `AUTH_JWT_PUBLIC_KEY`, export it with `openssl rsa -in jwt.key -pubout -out jwt.pub`.

### 3.4 Helm-managed keys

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