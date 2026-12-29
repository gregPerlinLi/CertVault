# CertVault Helm Chart

## Overview

This Helm chart deploys the **CertVault** self-sign certificate management platform server on Kubernetes. It provides a scalable and configurable way to manage self-signed certificates.

- **Chart Name**: `cert-vault`
- **Description**: A Helm chart for CertVault self-signed SSL certificate management platform backend server.
- **Version**: `@project.version@`
- **App Version**: `@project.version@`

## Prerequisites

- Kubernetes 1.20+
- Helm 3.0+

## Installation

To install the chart with the release name `cert-vault`:

To install in a specific namespace:

```bash
kubectl create namespace cert-vault
helm repo add cert-vault https://gregperlinli.github.io/certvault-charts/
helm repo update
helm -n cert-vault upgrade --install cert-vault/cert-vault
```


## Configuration

The following table lists the configurable parameters of the CertVault chart and their default values.

| Parameter                                   | Description                                                           | Default Value              |
|---------------------------------------------|-----------------------------------------------------------------------|----------------------------|
| `image.registry`                            | Docker image registry URL                                             | `ghcr.io`                  |
| `image.repository`                          | Docker image repository                                               | `gregperlinli/certvault`   |
| `image.tag`                                 | Docker image tag                                                      | `latest`                   |
| `image.pullPolicy`                          | Image pull policy                                                     | `IfNotPresent`             |
| `global.defaultStorageClass`                | Storage class for persistent volumes                                  | `standard`                 |
| `replicaCount`                              | Number of pod replicas                                                | `1`                        |
| `springBoot.profile`                        | Active Spring Boot profile                                            | `dev`                      |
| `springBoot.logging.level`                  | Logging levels for different packages                                 | See `values.yaml`          |
| `springBoot.javaOpts`                       | JVM options                                                           | See `values.yaml`          |
| `service.ports.business`                    | Business port for the application                                     | `1888`                     |
| `server.baseUrl` | External URL users open in the browser (OIDC callbacks, default AIA base); must be the real public address | `http://127.0.0.1:1888` |
| `server.forwardHeadersStrategy` | Trust of `X-Forwarded-*`: `native` (internal proxies), `framework` (anyone), `none` | `native` |
| `branding.name` | Name of the installation in the web UI | `CertVault` |
| `branding.logo` | Its logo: an https address or a data URL; `""` shows the CertVault logo | `""` |
| `pki.baseUrl` | Base URL of the CA Issuers link (AIA); `null` uses `server.baseUrl`, `""` omits AIA | `null` |
| `pki.policyOids` | Certificate policy OIDs of SSL certificates, comma separated | `2.23.140.1.2.2` |
| `pki.cpsUrl` | CPS URL added as a policy qualifier | `""` |
| `pki.crlBaseUrl` | Base URL of the CRL Distribution Point; `""` writes no CDP (CRLs are still published) | `""` |
| `pki.crlValidity` | Validity of each published CRL | `7d` |
| `pki.profileIdentifier` | Reverse-DNS prefix of Apple configuration profiles; `""` uses the reversed host of `server.baseUrl` | `""` |
| `audit.retentionDays` | Days to keep audit entries, `0` keeps them forever | `180` |
| `audit.stdout` | Also print audit entries to stdout as JSON lines | `true` |
| `mcp.enabled` | Serve the MCP endpoint (`/mcp`) for AI clients | `false` |
| `mcp.protocol` | `stateless` (MCP 2025 revisions) or `modern` (2026-07-28 revision) | `stateless` |
| `mcp.rateLimitPerMinute` | MCP requests per API token and minute on each replica (`0`: unlimited) | `60` |
| `mcp.issueRateLimitPerMinute` | Certificates issued or renewed through MCP per token and minute on each replica | `10` |
| `mcp.privkeyLinkTtl` | Lifetime of one-time private key download links | `10m` |
| `mcp.requestStateSecret` | Modern protocol only: at least 32 bytes, the same on every replica; stored in the Secret | `""` |
| `oauthServer.enabled` | OAuth sign-in for AI clients and the CLI; needs an https `server.baseUrl` | `false` |
| `oauthServer.accessTokenTtl` | Lifetime of access tokens | `1h` |
| `oauthServer.refreshTokenTtl` | An application unused for this long has to be authorized again | `30d` |
| `oauthServer.cimd.enabled` | Accept clients identified by an https URL, which the server fetches (outbound access) | `true` |
| `oauthServer.cimd.allowedHosts` | Hosts these documents may be fetched from; `[]` for any public host | `[]` |
| `oauthServer.dcr.enabled` | Let clients register themselves; needed when the server has no outbound access | `true` |
| `management.endpointsInclude` | Actuator endpoints exposed on the management port | `health,info,prometheus` |
| `management.healthShowDetails` | Health details visibility (`never`, `when-authorized`, `always`) | `when-authorized` |
| `oidc.enabled`                              | Enable OIDC authentication                                            | `false`                    |
| `oidc.providers`                            | OIDC providers configuration                                          | See `values.yaml`          |
| `geoip.type`                                | How to get GeoIP data (ip-api.com or mmdb)                            | `ip-api.com`               |
| `geoip.mmdb`                                | GeoIP database file configuration                                     | See `values.yaml`          |
| `init.superadmin`                           | Superadmin account configuration                                      | See `values.yaml`          |
| `encrypt.rsa.key`                           | RSA encryption configuration                                          | See `values.yaml`          |
| `auth.jwt` | Access token signing key, lifetime and issuer | See `values.yaml` |
| `auth.refreshToken` | Refresh token lifetime and cookie (`cookieSecure`, `cookieName`, `cookieSameSite`) | See `values.yaml` |
| `auth.session.retentionDays` | Days to keep records of ended login sessions, `0` keeps them forever | `90` |
| `auth.passkey.enabled` | Sign in and confirm sensitive operations with passkeys (WebAuthn); needs an https `server.baseUrl` with a host name | `true` |
| `auth.passkey.rpId` | Domain passkeys belong to, empty for the host of `server.baseUrl`. Changing it makes existing passkeys unusable | `""` |
| `auth.passkey.rpName` | Name shown by the browser | `CertVault` |
| `auth.passkey.origins` | Comma separated web origins passkeys may be used on, empty for `server.baseUrl` | `""` |
| `auth.cors.allowedOrigins` | Comma separated allowed CORS origins, empty disables CORS | `""` |
| `auth.oauthSuccessRedirect` | Where the browser goes after a successful OIDC login | `/` |
| `apiDocs.enabled`                           | Enable Swagger UI                                                     | `true`                     |
| `service.ports.management`                  | Management port for the application                                   | `1999`                     |
| `serviceMonitor.enabled`                    | Enable Prometheus service monitor                                     | `true`                     |
| `serviceMonitor.path`                       | Path for Prometheus metrics endpoint                                  | `/actuator/prometheus`     |
| `serviceMonitor.port`                       | Port for Prometheus metrics endpoint                                  | `1999`                     |
| `probes.enabled`                            | Startup, readiness and liveness probes; they need `health` in `management.endpointsInclude` | `true` |
| `probes.startupSeconds`                     | Time a pod has to start, including database migrations                | `300`                      |
| `resources.requests.cpu`                    | CPU request for the application container                             | `500m`                     |
| `resources.requests.memory`                 | Memory request for the application container                          | `512Mi`                    |
| `resources.limits.cpu`                      | CPU limit for the application container                               | `1000m`                    |
| `resources.limits.memory`                   | Memory limit for the application container                            | `1024Mi`                   |
| `database.type`                             | Database type (mysql or postgresql)                                   | `postgresql`               |
| `mysql.internal`                            | Use internal MySQL instance                                           | `false`                    |
| `mysql.auth.rootPassword`                   | Root user password for internal MySQL deployment                      | `your-mysql-root-password` |
| `mysql.auth.database`                       | Database name to use (used in internal deployment)                    | `certvault`                |
| `mysql.auth.username`                       | Username for MySQL access (used in internal deployment)               | `certvault`                |
| `mysql.auth.password`                       | Username for MySQL access (used in internal deployment)               | `your-mysql-password`      |
| `mysql.architecture`                        | The architecture of the MySQL deployment (standalone or cluster)      | `standalone`               |
| `mysql.metrics.enabled`                     | Enable metrics for MySQL                                              | `true`                     |
| `mysql.metrics.serviceMonitor.enabled`      | Enable Prometheus service monitor for MySQL metrics                   | `true`                     |
| `mysql.external.host`                       | Hostname or IP address of the external MySQL instance                 | `localhost`                |
| `mysql.external.port`                       | Port of the external MySQL instance                                   | `3306`                     |
| `mysql.external.database`                   | Database name to use (used in external deployment)                    | `certvault`                |
| `mysql.external.username`                   | Username for MySQL access (used in external deployment)               | `certvault`                |
| `mysql.external.password`                   | Password for MySQL access (used in external deployment)               | `your-mysql-password`      |
| `postgresql.internal`                       | Use internal PostgreSQL instance                                      | `false`                    |
| `postgresql.auth.postgresqlPassword`        | PostgreSQL password for internal PostgreSQL deployment                | `your-postgresql-password` |
| `postgresql.auth.database`                  | Database name to use (used in internal deployment)                    | `certvault`                |
| `postgresql.auth.username`                  | Username for PostgreSQL access (used in internal deployment)          | `certvault`                |
| `postgresql.auth.password`                  | Password for PostgreSQL access (used in internal deployment)          | `your-postgresql-password` |
| `postgresql.architecture`                   | The architecture of the PostgreSQL deployment (standalone or cluster) | `standalone`               |
| `postgresql.metrics.enabled`                | Enable metrics for PostgreSQL                                         | `true`                     |
| `postgresql.metrics.serviceMonitor.enabled` | Enable Prometheus service monitor for PostgreSQL metrics              | `true`                     |
| `postgresql.external.host`                  | Hostname or IP address of the external PostgreSQL instance            | `localhost`                |
| `postgresql.external.port`                  | Port of the external PostgreSQL instance                              | `5432`                     |
| `postgresql.external.database`              | Database name to use (used in external deployment)                    | `certvault`                |
| `postgresql.external.username`              | Username for PostgreSQL access (used in external deployment)          | `certvault`                |
| `postgresql.external.password`              | Password for PostgreSQL access (used in external deployment)          | `your-postgresql-password` |
| `ingress.enabled`                           | Enable ingress                                                        | `false`                    |
| `ingress.annotation`                        | Annotations for ingress                                               | `{}`                       |
| `ingress.hosts`                             | Hosts configuration for ingress                                       | See `values.yaml`          |
| `nodeSelector`                              | Node Selector configuration                                           | See `values.yaml`          |
| `nodeAffinity`                              | Node Affinity configuration                                           | See `values.yaml`          |
| `podAffinity`                               | Pod Affinity configuration                                            | See `values.yaml`          |

### OIDC providers

Only providers with `enabled: true` are rendered; removing or disabling a provider removes it on the next `helm upgrade`. The OIDC configuration and all passwords/keys are stored in a Secret, and the Deployment carries a checksum of it, so pods restart automatically whenever they change.

### PKI links and revocation

`pki.baseUrl` (AIA) and `pki.crlBaseUrl` (CRL Distribution Point) are written into every issued certificate and stay there until it expires. Use a stable host name served over plain **http**, without a redirect to https: clients download CA certificates and CRLs before they can trust any TLS certificate. Both paths are public (`/pki/ca/{uuid}.crt`, `/pki/crl/{uuid}.crl`), so you can route only `/pki/` of a dedicated host to the service, e.g. with a second ingress rule without TLS redirection.

The health indicator `/actuator/health/crl` on the management port reports DOWN when a CRL expires within 24 hours.

### OAuth sign-in for AI clients and the CLI

`oauthServer.enabled: true` lets AI clients (with `mcp.enabled`) and the CertVault CLI sign in through the browser. `server.baseUrl` must be the public **https** address without a path, otherwise the pod does not start. The default ingress path `/` is enough; if you route single paths, add `/mcp`, `/oauth`, `/device` and `/.well-known`. When the pods cannot reach the clients' websites directly (e.g. `claude.ai`, `chatgpt.com`; proxy variables are not used), set `oauthServer.cimd.enabled: false` and keep `oauthServer.dcr.enabled: true`.

### Several replicas

`replicaCount` above 1 is supported without extra components: sessions are stateless (JWT plus refresh tokens in the database), the OIDC login state travels in an encrypted cookie, and scheduled jobs (CRL refresh, audit retention, serial backfill) take a database lock so only one replica runs each. Flyway migrations also run under a database lock. Requirements:

- every replica must use the same JWT key: leave it to the chart (`<fullname>-keys`) or set `auth.jwt.privateKey`; never rely on the temporary key
- `server.baseUrl` must be the real external URL, the same for all replicas
- behind an ingress keep `server.forwardHeadersStrategy: native` so client addresses in audit logs and login records are correct

### Encryption and JWT keys

Leave `encrypt.rsa.key.privateKey` and/or `auth.jwt.privateKey` empty and the chart generates the missing RSA private key on `helm install`. Generated keys are stored in the Secret `<fullname>-keys`, reused on every `helm upgrade`, and kept on `helm uninstall` (`helm.sh/resource-policy: keep`). The public keys are derived from the private keys by the server, so `publicKey` can always be left empty.

Back up the `<fullname>-keys` Secret: the stored certificate private keys cannot be decrypted without the encryption key.

```shell
kubectl get secret <fullname>-keys -o jsonpath='{.data.SPRING_RSA_PRIVATE_KEY}' | base64 -d > certvault-encrypt.key
```

## Dependencies

- **MySQL**: Version `8.0.28` from [Bitnami Charts](https://charts.bitnami.com/bitnami).
- **PostgreSQL**: Version `14.5` from [Bitnami Charts](https://charts.bitnami.com/bitnami).

## Maintainers

- **Name**: gregPerlinLi
- **Email**: lihaolin13@outlook.com

## Source Code

- [GitHub Repository](https://github.com/gregPerlinLi/CertVault)
- [Helm Chart](https://github.com/gregPerlinLi/certvault-charts)

## License

This project is licensed under the Apache 2.0 License. See the [LICENSE](https://github.com/gregperlinli/cert-vault/blob/main/LICENSE) file for details.
