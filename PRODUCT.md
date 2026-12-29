# Product

<!-- impeccable:product-schema 1 -->

## Platform

web

## Users

Two groups use the same web app, and roles control what each one sees:

- **Admins (Admin / Superadmin roles):** run the organization's private PKI. They create or import CA certificates, bind CAs to users, manage users and roles, and watch sessions and usage stats. Superadmins can also manage admins.
- **Requesters (User role):** developers and service owners who sign in, usually through OIDC, to request, view, renew, export, and download SSL certificates from the CAs bound to them. They also manage their own profile, password, sessions, and API tokens.

Typical setting: an internal tool inside an organization's DevOps, microservice, or IoT environment. People use it occasionally and with a specific task in mind, such as "issue a cert for this service", "renew before it expires", or "give this team access to that CA".

## Product Purpose

CertVault automates the issuance, management, and lifecycle control of self-signed SSL/TLS certificates. It replaces manual openssl workflows and scattered key files with one central, access-controlled place. Success means certificates get issued and renewed without human error, expiry is visible ahead of time, private keys never leak, and each person only reaches the CAs they are allowed to use.

## Positioning

- A real multi-user web UI with RBAC and CA-to-user binding for self-signed PKI, where XCA, raw openssl, and API-only tools offer no shared, permissioned interface.
- Easy to self-host: Docker Compose or Helm, MySQL or PostgreSQL, and OIDC are supported out of the box.
- API-first: the [CertVault CLI](https://github.com/gregPerlinLi/CertVaultCLI) and a public API spec support scripted issuance and renewal alongside the UI.
- Security by default: sensitive data such as private keys is encrypted at rest, and login records and session control are built in.

## Operating Context

- Self-hosted by the organization. Deployed with Docker Compose (`docker-compose/`) or Helm (`server/helm`, [certvault-charts](https://github.com/gregPerlinLi/certvault-charts)).
- Sign-in uses local username and password or OIDC.
- Prometheus metrics feed Grafana for expiry and system monitoring, outside the UI.
- API docs: https://gregperlinli.github.io/certvault-api-doc/
- Core routes: sign-in; dashboard overview; CA certificates; SSL certificates; CA binding (admin); users (admin); account profile and security (sessions, API tokens).

## Capabilities and Constraints

- Capabilities: create and import CAs; issue, view, comment, export, and renew SSL and CA certificates; bind and unbind CAs to users; manage users and roles (User, Admin, Superadmin); view online and offline sessions; manage API tokens; see role-scoped dashboard stats.
- Frontend stack (must be kept): Vue 3 + Vite + TypeScript, **PrimeVue 4** components with `@primeuix/themes`, **TailwindCSS v4** (`tailwindcss-primeui`), and PrimeIcons. Backend: Spring Boot, Java.
- Terminology: "CA certificate", "SSL certificate", "binding" (granting a user access to a CA), "renew", "export", "superadmin".
- The UI must work in both English and Chinese (简体中文). The project docs are bilingual, so layouts must handle CJK text and different string lengths. The UI has no i18n framework yet (`<html lang="en">`); this is an open item.
- Open item: the README advertises audit logs, but the UI currently shows only login and session records. Do not present a full audit trail until one exists.

## Brand Commitments

- Name: **CertVault**.
- Existing logo must be kept: `docs/img/Logo.svg`, `LogoBlack.svg`, `LogoWhite.svg`, `Banner.svg`, and `frontend/src/assets/logo.svg`.
- Open source under Apache 2.0, maintained by gregPerlinLi with community contributors.

## Evidence on Hand

- Product screenshots: `docs/img/readme/` (dashboard in dark and light, SSL certificates, certificate chain, command palette, AI clients), each in English and Chinese, with fictional data.
- Docs: `README.md` / `README_CN.md`, `docs/Deployment*.md`, `docs/Configuration*.md`.
- Related projects: CertVault CLI, CertVault Charts, CertVault API Docs.
- Not on hand: customer names, testimonials, adoption numbers, benchmarks, or security certifications. Do not fabricate any of these.

## Product Principles

1. **Least privilege is visible.** Each role sees and can act on only what it is permitted to. Scope (which CA, whose certificate) is always clear.
2. **Lifecycle over inventory.** Expiry, renewal, and validity status come before raw lists. A certificate nearing expiry should never be a surprise.
3. **Secrets stay guarded.** Exporting or revealing private keys and other sensitive actions are deliberate, confirmed, and never accidental.
4. **The UI and the API tell the same story.** Anything done in the UI maps cleanly to the API and CLI, using consistent terminology.
5. **Self-hosting stays simple.** UI features must not add infrastructure dependencies beyond the supported deployment stack.

## Accessibility & Inclusion

- Required standard: **WCAG 2.2 AA**.
- Bilingual audience (English and Chinese). Typography and layout must handle CJK text.
