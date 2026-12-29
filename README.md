<div align="center">

<img src="docs/img/Logo.svg" width="320" alt="CertVault">

**Run your own certificate authority, with a web UI your whole team can use.**

[![Release](https://img.shields.io/github/v/release/gregPerlinLi/CertVault)](https://github.com/gregPerlinLi/CertVault/releases)
[![CI](https://img.shields.io/github/actions/workflow/status/gregPerlinLi/CertVault/backend-ci.yaml?branch=dev)](https://github.com/gregPerlinLi/CertVault/actions/workflows/backend-ci.yaml)
[![License](https://img.shields.io/github/license/gregPerlinLi/CertVault)](LICENSE)

[中文](README_CN.md) · **English**

[Quick start](#quick-start) · [Documentation](https://github.com/gregPerlinLi/CertVault/wiki) · [CLI](https://github.com/gregPerlinLi/CertVaultCLI) · [Changelog](CHANGELOG.md)

</div>

<picture>
  <source media="(prefers-color-scheme: light)" srcset="docs/img/readme/dashboard-light.en.webp">
  <img src="docs/img/readme/dashboard.en.webp" alt="The dashboard with the trust constellation and the expiry runway">
</picture>

CertVault is a self-hosted private PKI for internal services, test environments and devices. Administrators create or import CAs and decide who may use them. Users request, renew and export SSL certificates themselves, in the browser, in the terminal, over the API or through an AI client.

## Features

- **Certificates:** request, renew, revoke and export them as PEM, DER, PFX or Apple profiles, with RSA, EC and Ed25519 keys.
- **CAs:** create roots and intermediates, import existing ones, publish revocation lists, and replace a root with cross-signing.
- **Access:** three roles, and each user only issues from the CAs they are bound to.
- **Sign-in:** password, passkeys, and OIDC providers.
- **Private keys:** encrypted in the database. Exporting one from the web UI needs the account password or a passkey.
- **Traceability:** an audit log of changes, private key exports and sign-ins.
- **Automation:** a [command line tool](https://github.com/gregPerlinLi/CertVaultCLI) that renews certificates on servers, a REST API with narrow token permissions, and MCP for AI clients.
- **Operations:** Docker or Kubernetes, PostgreSQL or MySQL, health checks and Prometheus metrics.
- **Interface:** English and Chinese, light and dark, on computers and phones.

## Screenshots

| Certificates | Certificate chain |
|---|---|
| ![List of SSL certificates with status and expiry](docs/img/readme/certificates.en.webp) | ![The chain of a certificate up to its root](docs/img/readme/chain.en.webp) |
| **Command palette** (`Ctrl+K` / `⌘K`) | **AI clients (MCP)** |
| ![Command palette with the certificates it found](docs/img/readme/palette.en.webp) | ![Connecting an AI client](docs/img/readme/mcp.en.webp) |

All data in the screenshots is fictional.

## Quick start

This runs CertVault with PostgreSQL on your own computer. You need Docker with Compose, and OpenSSL.

1. Save this as `compose.yaml` in an empty directory:

   ```yaml
   services:
     certvault:
       image: ghcr.io/gregperlinli/certvault:4.1.0
       restart: always
       depends_on:
         db:
           condition: service_healthy
       ports:
         - "127.0.0.1:1888:1888"
       environment:
         SPRING_PROFILES_ACTIVE: prod
         SERVER_BASE_URL: ${SERVER_BASE_URL}
         AUTH_REFRESH_COOKIE_SECURE: ${AUTH_REFRESH_COOKIE_SECURE:-true}
         DATABASE_TYPE: postgresql
         SPRING_DATASOURCE_DRIVER: org.postgresql.Driver
         SPRING_DATASOURCE_URL: jdbc:postgresql://db:5432/certvault
         SPRING_DATASOURCE_USERNAME: certvault
         SPRING_DATASOURCE_PASSWORD: ${DB_PASSWORD}
         SPRING_RSA_PRIVATE_KEY: ${RSA_PRIVATE_KEY}
         AUTH_JWT_PRIVATE_KEY: ${JWT_PRIVATE_KEY}
         SUPERADMIN_EMAIL: ${SUPERADMIN_EMAIL}
         SUPERADMIN_PASSWORD: ${SUPERADMIN_PASSWORD}
         ENABLE_OIDC: "false"
     db:
       image: postgres:17-alpine
       restart: always
       environment:
         POSTGRES_DB: certvault
         POSTGRES_USER: certvault
         POSTGRES_PASSWORD: ${DB_PASSWORD}
       volumes:
         - db-data:/var/lib/postgresql/data
       healthcheck:
         test: ["CMD", "pg_isready", "-U", "certvault", "-d", "certvault"]
         interval: 5s
         timeout: 3s
         retries: 20
   volumes:
     db-data:
   ```

2. Generate the keys and passwords in the same directory:

   ```bash
   umask 077
   openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out rsa.key
   openssl genpkey -algorithm RSA -pkeyopt rsa_keygen_bits:2048 -out jwt.key
   cat > .env <<EOF
   SERVER_BASE_URL=http://localhost:1888
   AUTH_REFRESH_COOKIE_SECURE=false
   DB_PASSWORD=$(openssl rand -hex 24)
   SUPERADMIN_EMAIL=admin@example.com
   SUPERADMIN_PASSWORD=$(openssl rand -hex 12)
   RSA_PRIVATE_KEY=$(openssl base64 -A -in rsa.key)
   JWT_PRIVATE_KEY=$(openssl base64 -A -in jwt.key)
   EOF
   ```

3. Start it, and show the password:

   ```bash
   docker compose up -d
   grep SUPERADMIN_PASSWORD .env
   ```

4. After a few seconds, open <http://localhost:1888> and sign in as `superadmin`. If the page does not open yet, `docker compose logs -f certvault` shows the progress; it is ready after `Started CertVaultApplication`.

> [!IMPORTANT]
> Keep a copy of `rsa.key` somewhere else. It encrypts all private keys in the database, and without it they cannot be recovered.

Next, [create a CA and issue your first certificate](https://github.com/gregPerlinLi/CertVault/wiki/Quick-Start). For a real installation, use HTTPS and follow the guide for [Docker](https://github.com/gregPerlinLi/CertVault/wiki/Deployment-Docker) or [Kubernetes](https://github.com/gregPerlinLi/CertVault/wiki/Deployment-Kubernetes).

## Terminal, scripts and CI

[CertVault CLI](https://github.com/gregPerlinLi/CertVaultCLI) (`cvcli`) has an interface for the terminal and commands for scripts. It can also renew the certificates of a server and reload its services.

```bash
curl -fsSL https://raw.githubusercontent.com/gregPerlinLi/CertVaultCLI/main/install.sh | sh
cvcli login https://certvault.example.com
cvcli cert list
```

The CLI signs in through the browser or with an API token. The browser needs `OAUTH_SERVER_ENABLED=true` and an HTTPS address on the server.

## AI clients

With MCP enabled on the server, OpenCode, Codex, Claude, Cursor and VS Code can look up, issue and renew certificates. They only get the permissions you allow, and never see a private key. See [AI clients (MCP)](https://github.com/gregPerlinLi/CertVault/wiki/MCP).

## Documentation

| You want to | Read |
|---|---|
| Understand CAs, chains, bindings and roles | [Concepts](https://github.com/gregPerlinLi/CertVault/wiki/Concepts) |
| Install certificates on servers and devices | [Export and install](https://github.com/gregPerlinLi/CertVault/wiki/Export-and-Install) |
| Use the command line | [CertVault CLI](https://github.com/gregPerlinLi/CertVault/wiki/CLI) |
| Call the API | [REST API](https://github.com/gregPerlinLi/CertVault/wiki/REST-API) |
| Look up a setting | [Configuration](https://github.com/gregPerlinLi/CertVault/wiki/Configuration) |
| Back up or upgrade | [Backup and upgrade](https://github.com/gregPerlinLi/CertVault/wiki/Backup-and-Upgrade) |
| Solve a problem | [Troubleshooting](https://github.com/gregPerlinLi/CertVault/wiki/Troubleshooting) |

## Build from source

You need JDK 25, Maven, Node.js 22 or later, and pnpm.

```bash
git clone https://github.com/gregPerlinLi/CertVault.git
cd CertVault
make    # writes certvault.jar
```

The server is written in Java with Spring Boot, the web UI in TypeScript with Vue and PrimeVue.

## Contributing

Bug reports and pull requests are welcome; please read [CONTRIBUTING.md](CONTRIBUTING.md) and the [code of conduct](CODE_OF_CONDUCT.md) first. Report vulnerabilities as described in [SECURITY.md](SECURITY.md), not in a public issue.

Related projects: [CertVault CLI](https://github.com/gregPerlinLi/CertVaultCLI) · [Helm charts](https://github.com/gregPerlinLi/certvault-charts) · [API documentation](https://gregperlinli.github.io/certvault-api-doc/)

## License

[Apache License 2.0](LICENSE)
