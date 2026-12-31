# Changelog

> **[中文](CHANGELOG_CN.md) | English**

All notable changes to CertVault. The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), newest version first. Versions that only changed the build, tests or documentation are left out.

Before upgrading, back up the database and the RSA key, and read the entries marked **Upgrading**. See also [Backup and upgrade](https://github.com/gregPerlinLi/CertVault/wiki/Backup-and-Upgrade) in the wiki.

## [Unreleased]

## 4.3.0 - 2026-12-31

### Added

- **Groups** (superadmins): put users into groups, and grant the admin or superadmin role to a whole group. The highest of a user's own role and the roles of their groups is in effect; after leaving the group, the own role counts again. Members whose role changes have to sign in again.
- **Group sync for sign-in providers**, off by default and set for each provider: at every sign-in, the user's memberships follow the groups the provider sends (`groups` claim, or another one such as `realm_access.roles`). Link a group to one or more groups of a provider, or have groups that are not linked created automatically. Created groups grant no role, and never take over an existing group.
- Granting the superadmin role to a group, or linking a group that grants it, needs the password or a passkey. Nobody can take away their own role this way.
- The user list and the profile show the groups of a user. Changes of groups and roles are audited.

### Upgrading

- `user.role` in the database is now the role in effect and is worked out by the server; the own role is in `user.own_role`. If you change roles directly in the database, change both.

## 4.2.0 - 2026-12-30

### Added

- **Messages**: a bell in the header shows how many messages are unread and the newest ones, and a new page lists all of them, with filters. Selecting a message opens the page where you can deal with it. There are messages about
  - private key exports the CLI asks for, and cross-signing requests: asked, approved, rejected or withdrawn;
  - SSL certificates and CAs that expire in 30 days, 7 days and 1 day, or have expired, and API tokens 7 days and 1 day before they expire;
  - your account: password changed or reset, passkeys added or removed, role changed, applications authorized, sessions or applications stopped because old credentials were used again;
  - CAs you use: assigned to you or no longer, disabled, enabled or revoked.
- Superadmins can send an announcement to all users, and withdraw it.
- Messages are kept for 90 days. They are marked as read by themselves once the request is answered, or the certificate or token is renewed, revoked or deleted.

### Changed

- On phones, the theme and language buttons moved from the header into the account menu.

## 4.1.5 - 2026-12-30

### Changed

- Trust constellation: cross-signing arrows light up and go dark the same way, starting at the CA you point at.

## 4.1.4 - 2026-12-30

### Changed

- Trust constellation: pointing at a star lights up the whole path to its root instead of only the link to its issuer. The light runs along the path, and draws back when you leave.

## 4.1.3 - 2026-12-30

### Security

- Spring Boot 4.2.1, with Actuator 4.2.1, Spring Security 7.2.1, the PostgreSQL driver 42.7.15 and Tomcat 11.0.30. This Tomcat fixes CVE-2026-118028, which concerns the RewriteValve; CertVault does not use it.

## 4.1.0 - 2026-12-29

### Added

- Command palette: the search field in the header, or Ctrl+K (⌘K on a Mac), finds certificates and CAs by name, owner or UUID, opens every page, and runs actions such as requesting a certificate, switching the theme or signing out. It works with the keyboard alone, and finds commands by their Chinese and English names.

### Fixed

- Searching certificates, CAs, tokens and sessions ignores upper and lower case on PostgreSQL too: `root` finds `Example Root CA`.

## 4.0.2 - 2026-12-29

### Added

- Helm chart: startup, readiness and liveness probes, so that a new pod gets requests only once it is ready, and an old one finishes its requests before it stops. **Upgrading**: if you changed `management.endpointsInclude`, it has to contain `health`, or set `probes.enabled: false`.

### Changed

- The MCP tools and instructions tell the AI to ask you before it installs the CLI, never to install it silently, and to offer the CLI's skill for AI agents in the same question.

### Fixed

- The calendar and other texts built into the components follow the language of the web UI. In Chinese the week starts on Monday.

## 4.0.1 - 2026-12-29

### Fixed

- The calendar for choosing a date, such as the expiry of an API token, was so transparent that the form behind it showed through. The account menu and the export menu of the audit log had the same background and are fixed too.
- In the trust constellation and the certificate chain, lines no longer show through faded stars, such as disabled CAs.

## 4.0.0 - 2026-12-28

The server side of CertVault CLI 4.0, which is released separately.

### Added

- **CLI requests**: the CLI can ask for the private keys of up to 20 SSL certificates, and you approve or reject the request in the web UI with your password or a passkey. Both show the same code. The keys are encrypted for the CLI process that asked and can be collected once.
- Token permission `ssl:privkey:unattended` for CI and scheduled jobs: exports the private keys of the owner's own certificates without a password. Such tokens must expire within one year, and creating, extending or rotating one needs the password or a passkey.
- Audit actions for requested, approved and rejected private key exports.

### Changed

- The MCP tools and instructions recommend the CLI for putting a private key on a machine, so that the key does not pass through the AI.

## [3.12.2] - 2026-12-27

### Added

- This changelog.

### Changed

- The logo in the About dialog is drawn like the one on the loading screen.

## 3.12.0 - 2026-12-27

### Added

- Name and logo of the installation can be changed under System settings, or with `BRANDING_NAME` and `BRANDING_LOGO`.
- About dialog with the version, the license and links to the documentation.

## 3.11.2 - 2026-12-27

### Changed

- Email addresses must be unique. An address that users change themselves has to be confirmed by a superadmin before it can link an external account.
- Changing a password ends all other sessions. Resetting one ends all sessions of the user, and can also revoke their API tokens and applications.

### Fixed

- The expiry runway left out the most urgent certificates when there were more than 100.

### Security

- Importing the username of a deleted account restored that account with its certificates and private keys. Such usernames are now refused.
- Users could enter the address of somebody else and receive that person's external sign-in.
- Revoked certificates and CAs could be renewed, which kept the old key and removed the revoked status.

**Upgrading:** all existing email addresses count as confirmed. Look through them once, above all those of admins and superadmins.

## 3.11.1 - 2026-12-25

### Added

- The sidebar can be pinned or floating.

## 3.11.0 - 2026-12-25

### Added

- Sign-in providers (OIDC / OAuth2) can be managed under System settings, including those from the environment.

## 3.10.0 - 2026-12-25

### Added

- System settings: superadmins can change 23 settings in the web UI, without a restart.

**Upgrading:** values saved there take precedence over environment variables and Helm values.

## 3.9.1 - 2026-12-25

### Changed

- New CA binding page: CAs and users side by side, undo for single changes, and selections that are kept across pages.
- Passkeys moved from Security to Profile.

## 3.9.0 - 2026-12-25

### Added

- Passkeys (WebAuthn) for signing in, and instead of the password when exporting private keys, cross-signing or changing the password.

## 3.8.9, 3.8.10 - 2026-12-25

### Added

- Records of ended sessions are deleted after 90 days (`AUTH_SESSION_RETENTION_DAYS`).

### Fixed

- The outline of selected token permissions was cut off.

**Upgrading:** set `AUTH_SESSION_RETENTION_DAYS=0` before the first start to keep older records.

## 3.8.1 to 3.8.8 - 2026-12-24

### Added

- Cross-signings in the trust constellation, the expiry runway and the chain analysis.
- Certificate details show the whole chain as a constellation.
- New loading screen.

### Fixed

- The Helm chart could not be published on GitHub.

## 3.8.0 - 2026-12-24

### Added

- Cross-signing between CAs on the platform, with requests and approval when the CAs have different owners.
- Certificate chains can be exported for the root that devices trust.

## 3.7.2 to 3.7.4 - 2026-12-24

### Changed

- Only the owner of a CA and superadmins can change its bindings.
- CAs issued outside the platform can no longer be renewed here; the button explains why.
- The trust constellation runs from top to bottom on phones.

### Fixed

- Path lengths of sub-CAs, and issuer names that made clients such as Go reject a chain.

## 3.7.0, 3.7.1 - 2026-12-23

### Added

- OAuth 2.1 authorization server for AI clients and the CLI, with a consent page, device codes and a list of authorized applications. Off by default (`OAUTH_SERVER_ENABLED`).

## 3.6.0, 3.6.1 - 2026-12-22

### Added

- MCP endpoint for AI clients, with 12 tools. Private keys are only handed out through one-time links. Off by default (`MCP_ENABLED`).
- "API & integrations" page with setup instructions for AI clients.

## 3.5.0 to 3.5.3 - 2026-12-19

### Added

- Fine-grained permissions for API tokens.
- API tokens can be edited, rotated and given any expiry date.
- Loading and transition animations throughout the web UI.

**Upgrading:** exporting private keys needs a separate permission. Existing tokens can no longer do so.

## 3.4.1 to 3.4.4 - 2026-12-18

### Added

- Export of Apple configuration profiles (`.mobileconfig`).
- Helm values for PKI, audit, reverse proxy and management endpoints.

## 3.4.0 - 2026-12-17

### Added

- Revocation of SSL certificates and intermediate CAs, with a published revocation list (CRL) per CA. Set `PKI_CRL_BASE_URL` to write its address into new certificates.

## 3.3.0 - 2026-12-17

### Changed

- The database schema is updated by Flyway. Existing databases are adopted at the first start.

## 3.2.1 - 2026-12-17

### Fixed

- External sign-in failed with several replicas.

## 3.2.0 - 2026-12-16

### Added

- New certificates carry key identifiers, the address of the issuing CA and certificate policies.

## 3.1.0 to 3.1.2 - 2026-12-16

### Added

- The certificate tools read PFX / PKCS#12 files.
- Compatibility mode for PFX exports, for old versions of Windows and macOS.

### Security

- PFX exports are encrypted with AES-256. Before, the certificate and private key in them were not encrypted, even with a password.

## 3.0.31 to 3.0.33 - 2026-12-14

### Added

- Analysis of certificate chains, completed from the platform's CAs and the system trust store.
- The certificate tools recognize the type of the input.

## 3.0.25 to 3.0.30 - 2026-12-13

### Added

- Single users can be created in the web UI, and superadmins both there and by CSV import.

### Fixed

- Dialogs and background on phones, above all in Safari.

## 3.0.23, 3.0.24 - 2026-12-11

### Added

- Audit log with filters and export, and "My activity" for every user.

### Changed

- New CAs can no longer use EC P-256.

**Upgrading:** audit entries are deleted after 180 days (`AUDIT_RETENTION_DAYS`).

## 3.0.20 to 3.0.22 - 2026-12-10

### Added

- Structured details of private keys in the certificate tools.
- Leaf CAs and expiring certificates stand out in the trust constellation.

### Fixed

- Private keys in PKCS#1 and SEC1 format are accepted.

## [3.0.19] - 2026-12-09

### Added

- Sorting and filters for all tables; superadmins can end single sessions.

### Fixed

- The search finds certificates by their owner.

## 3.0.18 - 2026-12-08

### Security

- Updated frontend dependencies with known vulnerabilities.

## 3.0.9 to [3.0.15] - 2026-12-06

### Added

- Certificate tools, and a page with the sessions and API tokens of all users.
- DER and PFX in the export dialog.
- Readable X.509 details.
- The Helm chart generates missing encryption and signing keys.

### Removed

- Redis is no longer needed.

## 3.0.1 to 3.0.8 - 2026-12-01

### Added

- Redesigned web UI with light and dark theme, English and Chinese, and a layout for phones.
- Editor for alternative names with type and value.

### Changed

- The Helm chart keeps passwords and keys in a Secret, and restarts pods when the configuration changes.

### Fixed

- Private keys stored before 3.0.0 could not be decrypted. They are encrypted again with the configured key at startup.
- Sign-in with OIDC providers that have no `user-name-attribute`.

## 3.0.0 - 2026-11-30

### Added

- API tokens with the scopes `read`, `write` and `admin`.
- External accounts are linked by verified email address.

### Changed

- **Breaking:** short-lived access tokens and a refresh cookie replace server-side sessions.

**Upgrading:** everyone has to sign in again. Scripts need an API token instead of a session cookie. Set `AUTH_JWT_PRIVATE_KEY` when running several replicas.

## 2.12.4 to 2.12.6 - 2026-11-30

### Changed

- Java 25 and Spring Boot 4.2.
- A random superadmin password is generated when none is configured.

### Fixed

- Renewing an SSL certificate used the private key of the CA instead of its own.

### Security

- Searching bound CAs also returned CAs the user was not bound to.
- Removed built-in secrets from the production configuration. **Upgrading:** an RSA key is required (`SPRING_RSA_PRIVATE_KEY`).

## 2.12.0 to 2.12.3 - 2026-08-16

### Added

- Sessions of CertVault CLI and CLIX are recognized.

## [2.11.0] - 2025-12-16

### Changed

- OIDC is off by default in the Helm chart.

## [2.10.0] - 2025-12-06

### Added

- Development container.
- Values schema, security context and image options in the Helm chart.
- Container images are signed with cosign.

### Removed

- Images for `linux/arm/v7`.

## [2.4.0] - 2025-05-03

### Added

- Published API documentation.

### Fixed

- Users without a password can set one.

## [2.3.0] - 2025-04-29

### Added

- Analysis of private keys.
- Certificate chains can be exported with the root CA.
- Sorting of lists, and session control for superadmins.

## [2.0.0] - 2025-04-21

### Added

- EC and Ed25519 keys for CAs and SSL certificates.

## [1.9.0] - 2025-04-19

### Added

- Page for binding users to CAs.
- Conversion between PEM and DER.
- systemd unit.

## [1.8.3] - 2025-04-16

### Added

- Conversion between PEM and PFX.

## [1.8.1] - 2025-04-14

### Added

- Location of sign-ins (GeoIP).
- Several OIDC providers at the same time.

## [1.6.0] - 2025-04-11

### Added

- Sign-in with GitHub, logos of sign-in providers, and configurable scopes.

## [1.5.0] - 2025-04-10

### Fixed

- Certificates could be valid for longer than the CA that issued them.

## [1.4.1] - 2025-04-09

### Added

- Sign-in with the email address.

### Fixed

- Path length of sub-CAs.

## [1.3.1] - 2025-04-07

### Added

- Sign-in records, and signing users out.

## [1.2.0] - 2025-04-05

### Added

- OpenAPI documentation (Swagger UI).

## [1.1.2] - 2025-04-01

### Added

- PostgreSQL support.

## [1.0.0] - 2025-04-01

First release: root and intermediate CAs, SSL certificates, import of CAs, user management with three roles, binding of users to CAs, OIDC sign-in, Docker Compose files and a Helm chart.

[Unreleased]: https://github.com/gregPerlinLi/CertVault/commits/dev
[3.12.2]: https://github.com/gregPerlinLi/CertVault/releases/tag/v3.12.2
[3.0.19]: https://github.com/gregPerlinLi/CertVault/releases/tag/v3.0.19
[3.0.15]: https://github.com/gregPerlinLi/CertVault/releases/tag/v3.0.15
[2.11.0]: https://github.com/gregPerlinLi/CertVault/releases/tag/v2.11.0
[2.10.0]: https://github.com/gregPerlinLi/CertVault/releases/tag/v2.10.0
[2.4.0]: https://github.com/gregPerlinLi/CertVault/releases/tag/v2.4.0
[2.3.0]: https://github.com/gregPerlinLi/CertVault/releases/tag/v2.3.0
[2.0.0]: https://github.com/gregPerlinLi/CertVault/releases/tag/v2.0.0
[1.9.0]: https://github.com/gregPerlinLi/CertVault/releases/tag/v1.9.0
[1.8.3]: https://github.com/gregPerlinLi/CertVault/releases/tag/v1.8.3
[1.8.1]: https://github.com/gregPerlinLi/CertVault/releases/tag/v1.8.1
[1.6.0]: https://github.com/gregPerlinLi/CertVault/releases/tag/v1.6.0
[1.5.0]: https://github.com/gregPerlinLi/CertVault/releases/tag/v1.5.0
[1.4.1]: https://github.com/gregPerlinLi/CertVault/releases/tag/v1.4.1
[1.3.1]: https://github.com/gregPerlinLi/CertVault/releases/tag/v1.3.1
[1.2.0]: https://github.com/gregPerlinLi/CertVault/releases/tag/v1.2.0
[1.1.2]: https://github.com/gregPerlinLi/CertVault/releases/tag/v1.1.2
[1.0.0]: https://github.com/gregPerlinLi/CertVault/releases/tag/v1.0.0
