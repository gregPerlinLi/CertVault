# Connecting AI clients (MCP)

[中文](MCP_CN.md)

CertVault serves a [Model Context Protocol](https://modelcontextprotocol.io) endpoint at `/mcp`. AI clients such as OpenCode, Codex, Claude Code, Claude Desktop, Cursor and VS Code can use it to look up, issue and renew SSL certificates in plain language: "which certificates expire next month?", "issue a 90-day certificate for api.example.com".

The endpoint runs inside the CertVault server, keeps no session (any replica can answer), and acts as the user who signed the client in, with OAuth or an API token, under the same rules as the REST API.

## Enabling it

MCP is off by default. Turn it on with:

| Environment variable | Default | Description |
|---|---|---|
| `MCP_ENABLED` | `false` | Serve the endpoint at `/mcp` |
| `MCP_PROTOCOL` | `stateless` | `stateless`: the MCP 2025 revisions, which current clients speak. `modern`: the 2026-07-28 revision |
| `MCP_RATE_LIMIT_PER_MINUTE` | `60` | Requests per API token and minute, on each replica (`0`: unlimited) |
| `MCP_ISSUE_RATE_LIMIT_PER_MINUTE` | `10` | Certificates issued or renewed per API token and minute, on each replica |
| `MCP_PRIVKEY_LINK_TTL` | `10m` | Lifetime of one-time private key download links |
| `MCP_REQUEST_STATE_SECRET` | empty | `modern` only: at least 32 bytes, the same on every replica |

With Helm, set `mcp.enabled: true` and the other `mcp.*` values (see the chart README); `mcp.requestStateSecret` is stored in the Secret.

Set `SERVER_BASE_URL` to the public address: the private key links handed to AI clients point there.

The endpoint must be reachable at `/mcp` on the same host as the web UI. If a reverse proxy only forwards `/api`, also forward `/mcp`, without response buffering (`proxy_buffering off` in nginx), because answers may be streamed.

### Sign-in with OAuth

With the OAuth server on, clients open the browser for the user to sign in and choose the permissions, so no token has to be created or copied. It is off by default:

| Environment variable | Default | Helm value | Description |
|---|---|---|---|
| `OAUTH_SERVER_ENABLED` | `false` | `oauthServer.enabled` | Serve the authorization server at `/oauth/*` |
| `OAUTH_ACCESS_TOKEN_TTL` | `1h` | `oauthServer.accessTokenTtl` | Lifetime of access tokens |
| `OAUTH_REFRESH_TOKEN_TTL` | `30d` | `oauthServer.refreshTokenTtl` | An application unused for this long has to be authorized again |
| `OAUTH_CIMD_ENABLED` | `true` | `oauthServer.cimd.enabled` | Accept clients identified by an https URL (Client ID Metadata Documents) |
| `OAUTH_CIMD_ALLOWED_HOSTS` | empty | `oauthServer.cimd.allowedHosts` | Hosts these documents may come from, `*.example.com` for subdomains. Empty: any public host |
| `OAUTH_DCR_ENABLED` | `true` | `oauthServer.dcr.enabled` | Let clients register themselves (Dynamic Client Registration) |

- `SERVER_BASE_URL` must be the public **https** address without a path (http only works on localhost); the server does not start otherwise. It is the issuer, and tokens are bound to it: changing it means authorizing every application again.
- A reverse proxy must forward `/mcp`, `/oauth` and `/.well-known` in addition to `/api` and the web UI. If the proxy answers `/.well-known/acme-challenge` itself, forward the rest of `/.well-known`.
- CIMD makes the server fetch a document from the client's website, e.g. `claude.ai` for Claude Code and `chatgpt.com` for Codex. The server connects directly and ignores proxy variables such as `https_proxy`. If it cannot reach these sites (no internet access, or blocked in your region), set `OAUTH_CIMD_ENABLED=false`: clients then use DCR. Otherwise signing in stops at "This request cannot be handled", and the server logs `OAuth client metadata … not usable`.

## Connecting a client

The web UI shows the configuration for your server under **Account → API & integrations → Connect AI clients**.

### With OAuth

Add the server without any token, then sign in:

| Client | Configuration | Sign in |
|---|---|---|
| OpenCode | `"certvault": { "type": "remote", "url": "https://certvault.example.com/mcp" }` under `mcp.servers` | `opencode mcp auth certvault`, or `/mcps` |
| Codex | `[mcp_servers.certvault]` with `url = "https://certvault.example.com/mcp"` | `codex mcp login certvault` |
| Claude Code | `claude mcp add --transport http certvault https://certvault.example.com/mcp` | `/mcp`, select certvault |
| Cursor, VS Code | Only `url` (VS Code also `"type": "http"`) | When the client asks |
| Claude Desktop | `npx -y mcp-remote https://certvault.example.com/mcp` as the command | The browser opens on start |

The consent page shows the application, where the answer is sent and the permissions it asks for. Only the read permissions are selected at first; select issuing, renewing or private key links if the AI should do that. The name of an application is chosen by the application itself, so CertVault marks it as unverified. Agree only if you just started connecting.

Authorized applications are listed under **API & integrations → Authorized applications**. Revoking one takes effect at once. To change its permissions, sign in again from the client.

### With an API token

For automation, clients without OAuth, or servers with the OAuth server off. Choose **API token** in the panel:

1. **Create MCP token** creates a token named `MCP · <date>`, valid for 90 days, with the `read` scope and the `mcp` permission. The value is shown once.
2. Choose the client. The configuration is filled in with the endpoint and the new token; copy it.

To let the AI issue certificates, edit the token in the token list below the panel: add the `write` scope (or only `ssl:issue`, `ssl:renew`…), and `ssl:privkey` if it may hand out private key links.

The configurations, with `https://certvault.example.com` as the server:

**OpenCode** (`opencode.json` in the project, or `~/.config/opencode/opencode.json`)

```json
{
  "$schema": "https://opencode.ai/config.json",
  "mcp": {
    "servers": {
      "certvault": {
        "type": "remote",
        "url": "https://certvault.example.com/mcp",
        "oauth": false,
        "headers": { "Authorization": "Bearer cvt_..." }
      }
    }
  }
}
```

`"oauth": false` matters: OpenCode tries OAuth on remote servers by default; this tells it to use the token.

**Codex** (`~/.codex/config.toml`, shared by the CLI, IDE extension and desktop app)

```toml
[mcp_servers.certvault]
url = "https://certvault.example.com/mcp"
http_headers = { "Authorization" = "Bearer cvt_..." }
```

To keep the token out of the file, use `bearer_token_env_var = "CERTVAULT_TOKEN"` instead of `http_headers`.

**Claude Code**

```bash
claude mcp add --transport http certvault https://certvault.example.com/mcp \
  --header "Authorization: Bearer cvt_..."
```

**Cursor** (`~/.cursor/mcp.json`) and **VS Code** (`.vscode/mcp.json`, with `"servers"` and `"type": "http"`)

```json
{
  "mcpServers": {
    "certvault": {
      "url": "https://certvault.example.com/mcp",
      "headers": { "Authorization": "Bearer cvt_..." }
    }
  }
}
```

**Claude Desktop** connects to remote servers through `mcp-remote` (needs Node.js):

```json
{
  "mcpServers": {
    "certvault": {
      "command": "npx",
      "args": ["-y", "mcp-remote", "https://certvault.example.com/mcp",
               "--header", "Authorization:${CERTVAULT_AUTH}"],
      "env": { "CERTVAULT_AUTH": "Bearer cvt_..." }
    }
  }
}
```

## Tools

A client only sees the tools its token may call. Every tool works on the token owner's certificates, under the same ownership rules as the web UI (admins also see the certificates of their CAs).

| Tool | Permission | What it does |
|---|---|---|
| `whoami` | `mcp` | Account, role and token permissions |
| `list_ssl_certs` | `ssl:read` | Search certificates (20 per page, at most 100); summaries only |
| `get_ssl_cert` | `ssl:read` | Details, decoded X.509, revocation status, PEM with chain |
| `list_expiring_certs` | `ssl:read` | Certificates expiring within N days, soonest first |
| `list_cas` / `get_ca` | `ca:read` | CAs the account may issue from, with their PEM |
| `issue_ssl_cert` | `ssl:issue` | Issue a certificate; subject fields not given are copied from the CA |
| `renew_ssl_cert` | `ssl:renew` | Renew with the same key, optionally revoking the old version |
| `update_ssl_comment` | `ssl:comment` | Rename a certificate |
| `create_privkey_link` | `ssl:privkey` | One-time private key download link (see below) |
| `inspect_cert` | `tools` | Decode a certificate, chain, private key or PFX; key values are never returned |
| `convert_cert` | `tools` | Convert a certificate between PEM and DER (no private keys) |

Revoking and deleting certificates, and administration (CAs, users, bindings), are not available through MCP.

Tools carry the standard hints (`readOnlyHint`, `destructiveHint`), so clients ask before issuing or renewing.

## Prompts

| Prompt | Use |
|---|---|
| `expiry_review` | Review certificates expiring within N days and plan their renewal |
| `deploy_cert` | Step-by-step deployment to nginx, Apache, Caddy, Kubernetes, IIS… |
| `diagnose_cert` | Explain a TLS or certificate error and how to fix it |
| `issue_wizard` | Guided issuing: CA, names, validity |

They are written in English and ask the model to answer in the user's language.

## Private keys

Private keys never pass through MCP, because the model provider would see them. When an AI issues or renews a certificate, the result contains the certificate only. With the `ssl:privkey` permission it also contains a **one-time link**, `https://certvault.example.com/dashboard/privkey/<ticket>`:

- It opens a page of the web UI. The token's owner signs in there and downloads the key as PEM or as a password-protected PFX.
- It works once, expires after `MCP_PRIVKEY_LINK_TTL`, and is refused for every other account and for API tokens.
- If the AI can run commands on the machine that needs the key, the tools recommend `cvcli cert export` of the CertVault CLI instead: you approve the export under *CLI requests* in the web UI, and the key is written to a file. If the CLI is missing, the AI is told to ask you before installing it, and to offer the CLI's skill for AI agents along with it.
- Creating the link (`SSL_PRIVKEY_LINK`) and downloading the key (`SSL_PRIVKEY_EXPORT`) are both audited.

## Security notes

- The endpoint accepts OAuth access tokens issued for `/mcp`, and API tokens with the `mcp` permission, which must be selected explicitly. Sign-in sessions are refused, as are requests carrying an `Origin` header, which blocks browser pages from driving the endpoint.
- A read-only token cannot change anything. Narrow tokens down with permissions, set an expiry, and rotate or revoke a token from *Account → API & integrations* when a device is lost.
- Changes made through MCP are audited with the client `MCP`, the token, and the client's name (the client info sent with each request in the `modern` protocol, otherwise the `User-Agent`). Superadmins can filter the audit log by client. Read-only tool calls are not audited. The Prometheus counter `certvault_mcp_calls_total{tool,outcome}` counts every call.
- OAuth follows OAuth 2.1: PKCE is required, tokens are stored as hashes, and each refresh token works once. If a replaced one is used again, the whole authorization is revoked and audited (`OAUTH_REUSE`). Applications can only get the permissions of the tools above, never more than the account's current role allows. Changing the password does not revoke applications. Deleting the user does, and a superadmin can choose it when resetting a password.
- Superadmins see and revoke the applications of every user under *Sessions & tokens*.
- Rate limits are counted in memory on each replica. They stop a runaway agent; they are not a security boundary.

## Protocols

`stateless` serves the session-less Streamable HTTP transport of the MCP 2025 revisions, which current clients use. `modern` serves the 2026-07-28 revision: no initialization handshake, and client information comes with every request. Only switch to `modern` when your clients support it. Both protocols serve the same tools and prompts.
