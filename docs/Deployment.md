# Deployment Guide

> **[中文](Deployment_CN.md) | English**

---

## 1. JAR Package Deployment (Java Native)

### Prerequisites

- Java 25 JDK
- MySQL/PostgreSQL database
- GeoLite2-City.mmdb (MaxMind database for IP geolocation)

### Steps

#### 1. Download release JAR from GitHub

[CertVault Release](https://github.com/gregPerlinLi/CertVault/releases)

```bash
curl -L --output certvault.jar https://github.com/gregPerlinLi/CertVault/releases/latest/download/certvault.jar
```

#### 2. Prepare configuration files

```bash
wget https://raw.githubusercontent.com/gregPerlinLi/CertVault/main/application.yml.example
cp application.yml.example application.yml
nano application.yml # Configure database and RSA key settings
```

#### 3. Deploy as systemd service (Linux)

```bash
wget https://raw.githubusercontent.com/gregPerlinLi/CertVault/main/certvault.service
nano certvault.service # Set service name and other parameters
sudo cp certvault.service /etc/systemd/system/
sudo systemctl --daemon-reload
sudo systemctl enable --now certvault
```

#### 4. Verify deployment

```bash
curl -I http://localhost:1888/api/v1/
```

### Configuration Parameters

```yaml
spring:
  datasource:
    url: jdbc:postgresql://127.0.0.1:5432/cert_vault?sslmode=disable
    username: root
    password: changeme
  sql:
    init:
      platform: postgresql
encrypt:
  rsa:
    key:
      # Required. PEM (PKCS#1 or PKCS#8), Base64 of a PEM file, or Base64 DER
      private-key: changeme
      # Optional. Derived from the private key when omitted
      # public-key: changeme
```

> **Note:** the RSA encryption private key is required outside Helm. Back it up: if it is lost, stored private keys cannot be decrypted. The JWT signing key (`auth.jwt.private-key`) is optional; a temporary key is generated when it is missing. See [Configuration](Configuration.md#32-key-configuration).

---

## 2. Docker Deployment

### Options

- MySQL: `docker-compose-with-mysql.yml`
- PostgreSQL: `docker-compose-with-postgres.yml`
- External MySQL: `docker-compose-with-external-mysql.yml`
- External PostgreSQL: `docker-compose-with-external-postgres.yml`

### Steps (Example with Internal PostgreSQL)

#### 1. Clone repository

```bash
git clone https://github.com/gregPerlinLi/CertVault.git
cd CertVault/docker-compose
```

#### 2. Prepare configuration

```bash
nano .env # Set variables (RSA_PRIVATE_KEY is required, RSA_PUBLIC_KEY is optional)
nano application.yml # Configure detailed settings
```

#### 3. Deploy

```bash
docker-compose -f docker-compose-with-postgres.yml up -d
```

#### 4. Verify

```bash
docker ps | grep cert-vault
curl -I http://localhost:1888/api/v1/
```
### Key Configuration Files
- `docker-compose-with-postgres.yml` (default)
- `GeoLite2-City.mmdb` (required for IP geolocation)
- `application.yml` (other detailed configuration, like OIDC)

---

## 3. Helm Chart Deployment (Kubernetes)

### Prerequisites

- Kubernetes 1.20+
- Helm 3.0+
- Persistent Volume support

### Steps

#### 1. Add chart repository

```bash
helm repo add certvault https://gregperlinli.github.io/certvault-charts
```

#### 2. Pull chart

```bash
helm pull certvault/certvault --untar
```

#### 3. Edit configuration

```bash
cd certvault
nano values.yaml
```

#### 4. Deploy

```bash
helm --namespace certvault \
  --create-namespace \
  upgrade --install \
  certvault .
```

#### 5. Verify

```bash
curl -I http://svc-ip:1888/api/v1/
```

### Keys

If the RSA encryption key (`encrypt.rsa.key.*`) and JWT signing key (`auth.jwt.*`) are left empty (or `changeme`) in `values.yaml`, the chart generates them at install time. They are stored in a Secret named `<release fullname>-keys`, annotated `helm.sh/resource-policy: keep`, and reused on upgrades. Keep that Secret and back it up: losing the RSA encryption key means stored private keys cannot be decrypted.

You can also provide your own keys. Private keys may be PEM (PKCS#1 `BEGIN RSA PRIVATE KEY` or PKCS#8), Base64 of a PEM file, or Base64 DER; public keys are optional and derived from the private keys when omitted.

```bash
# Release "certvault" -> Secret "certvault-cert-vault-keys"
kubectl -n certvault get secret certvault-cert-vault-keys -o yaml > certvault-keys-backup.yaml
```

### Configuration Options

See [CertVault Helm Chart | certvault-charts](https://gregperlinli.github.io/certvault-charts/)

---

## 4. Source Code Deployment

### Prerequisites

- JDK 25
- Node.js 18+
- Maven 3.8+
- NPM & PNPM package manager

### Steps

#### 1. Clone repository
```bash
git clone https://github.com/gregPerlinLi/CertVault.git
cd CertVault
```

#### 2. Build project

```bash
make
```

#### 3. Deploy

```bash
make install
```

---

## Common Configuration Environment Parameters

| Parameter                | Description                      | Example                                                                    |
|--------------------------|----------------------------------|----------------------------------------------------------------------------|
| `DATABASE_TYPE`          | Database type (mysql/postgresql) | `DATABASE_TYPE=postgresql`                                                 |
| `DATABASE_URL`           | Database connection URL          | `DATABASE_URL=jdbc:postgresql://127.0.0.1:5432/cert_vault?sslmode=disable` |
| `SUPERADMIN_PASSWORD`    | Initial super admin password     | `SUPERADMIN_PASSWORD=admin123`                                             |
| `SPRING_PROFILES_ACTIVE` | Activate environment profile     | `prod`/`dev`                                                               |
| `SPRING_SERVER_PORT`     | Exposed service port             | `SPRING_SERVER_PORT=1888`                                                  |
| `SPRING_RSA_PRIVATE_KEY` | RSA encryption private key (required outside Helm; PEM, Base64 PEM or Base64 DER) | `SPRING_RSA_PRIVATE_KEY="$(cat rsa.key)"`          |
| `SPRING_RSA_PUBLIC_KEY`  | RSA encryption public key (optional, derived from the private key) | `SPRING_RSA_PUBLIC_KEY="$(cat rsa.pub)"`                          |
| `AUTH_JWT_PRIVATE_KEY`   | JWT signing private key (optional, a temporary key is generated when missing) | `AUTH_JWT_PRIVATE_KEY="$(cat jwt.key)"`                |
| `AUTH_JWT_PUBLIC_KEY`    | JWT signing public key (optional, derived from the private key) | `AUTH_JWT_PUBLIC_KEY="$(cat jwt.pub)"`                               |
| `SERVER_BASE_URL` | External URL users open in the browser; must be the real public address | `SERVER_BASE_URL=https://certvault.example.com` |
| `SERVER_FORWARD_HEADERS_STRATEGY` | Trust of `X-Forwarded-*`: `native` (default), `framework`, `none` | `SERVER_FORWARD_HEADERS_STRATEGY=native` |
| `BRANDING_NAME` | Name of the installation in the web UI (default `CertVault`) | `BRANDING_NAME=Example PKI` |
| `BRANDING_LOGO` | Its logo: an https address or a data URL (default: the CertVault logo) | `BRANDING_LOGO=https://example.com/logo.svg` |
| `PKI_BASE_URL` | Base URL of the AIA CA Issuers link (default: `SERVER_BASE_URL`, empty omits it) | `PKI_BASE_URL=http://pki.example.com` |
| `PKI_CRL_BASE_URL` | Base URL of the CRL Distribution Point (empty: no CDP) | `PKI_CRL_BASE_URL=http://pki.example.com` |
| `PKI_CRL_VALIDITY` | Validity of each CRL (default `7d`) | `PKI_CRL_VALIDITY=7d` |
| `PKI_PROFILE_IDENTIFIER` | Reverse-DNS prefix of Apple configuration profiles (default: reversed host of `SERVER_BASE_URL`) | `PKI_PROFILE_IDENTIFIER=cn.edu.gdut.nic.certvault` |
| `PKI_POLICY_OIDS / PKI_CPS_URL` | Certificate policies and CPS URL of SSL certificates | `PKI_POLICY_OIDS=2.23.140.1.2.2` |
| `AUTH_SESSION_RETENTION_DAYS` | Days to keep records of ended login sessions, 0 keeps them forever (default 90) | `AUTH_SESSION_RETENTION_DAYS=180` |
| `AUTH_PASSKEY_ENABLED` | Let users sign in and confirm sensitive operations with passkeys (default `true`) | `AUTH_PASSKEY_ENABLED=false` |
| `AUTH_PASSKEY_RP_ID` | Domain passkeys belong to. Changing it makes all existing passkeys unusable (default: host of `SERVER_BASE_URL`) | `AUTH_PASSKEY_RP_ID=example.com` |
| `AUTH_PASSKEY_RP_NAME` | Name shown by the browser (default `CertVault`) | `AUTH_PASSKEY_RP_NAME=CertVault` |
| `AUTH_PASSKEY_ORIGINS` | Comma separated web origins passkeys may be used on (default `SERVER_BASE_URL`) | `AUTH_PASSKEY_ORIGINS=https://cv.example.com` |
| `AUDIT_RETENTION_DAYS` | Days to keep audit entries, 0 keeps them forever (default 180) | `AUDIT_RETENTION_DAYS=365` |
| `AUDIT_STDOUT` | Print audit entries to stdout as JSON lines (default true) | `AUDIT_STDOUT=false` |
| `MCP_ENABLED` | Serve the MCP endpoint `/mcp` for AI clients (default false, see [MCP](MCP.md)) | `MCP_ENABLED=true` |
| `MCP_PROTOCOL` | `stateless` (default) or `modern` | `MCP_PROTOCOL=stateless` |
| `MCP_RATE_LIMIT_PER_MINUTE / MCP_ISSUE_RATE_LIMIT_PER_MINUTE` | MCP requests / certificates issued per token and minute (default 60 / 10) | `MCP_RATE_LIMIT_PER_MINUTE=120` |
| `MCP_PRIVKEY_LINK_TTL` | Lifetime of one-time private key links (default `10m`) | `MCP_PRIVKEY_LINK_TTL=15m` |
| `MCP_REQUEST_STATE_SECRET` | `modern` only: at least 32 bytes, the same on every replica | `MCP_REQUEST_STATE_SECRET="$(openssl rand -hex 32)"` |
| `OAUTH_SERVER_ENABLED` | Serve the OAuth 2.1 authorization server at `/oauth/*`; needs an https `SERVER_BASE_URL` without a path (default `false`) | `OAUTH_SERVER_ENABLED=true` |
| `OAUTH_ACCESS_TOKEN_TTL` | Lifetime of access tokens (default `1h`) | `OAUTH_ACCESS_TOKEN_TTL=30m` |
| `OAUTH_REFRESH_TOKEN_TTL` | An application unused for this long has to be authorized again (default `30d`) | `OAUTH_REFRESH_TOKEN_TTL=7d` |
| `OAUTH_CIMD_ENABLED` | Accept clients identified by an https URL, which the server fetches (needs outbound access) (default `true`) | `OAUTH_CIMD_ENABLED=false` |
| `OAUTH_CIMD_ALLOWED_HOSTS` | Comma separated hosts these documents may come from, `*.example.com` for subdomains; empty for any public host | `OAUTH_CIMD_ALLOWED_HOSTS=claude.ai,*.example.com` |
| `OAUTH_DCR_ENABLED` | Let clients register themselves (Dynamic Client Registration) (default `true`) | `OAUTH_DCR_ENABLED=false` |

## Verification

After deployment, access:
- UI: `http://<host>:1888`
- Health check: `http://<host>:1999/actuator/health`
- Swagger API docs: `http://<host>:1888/developer-api`

## Troubleshooting

- Database connection issues: Check environment variables and `application.yml` settings
- Docker issues: Check docker compose file and `application.yml` settings
- Helm issues: Run `helm -n cert-vault ls` to verify release status
- How to retrieve the logs:
  - For JAR package and Source Code deployment: `journalctl -xeu certvault.service -f`
  - For Docker deployment: `docker-compose logs -f`
  - For Helm deployment: `kubectl -n cert-vault logs -f deployments/cert-vault`
