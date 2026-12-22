# Connecting AI clients (MCP)

[中文](MCP_CN.md)

CertVault serves a [Model Context Protocol](https://modelcontextprotocol.io) endpoint at `/mcp`. AI clients such as OpenCode, Codex, Claude Code, Claude Desktop, Cursor and VS Code can use it to look up, issue and renew SSL certificates in plain language: "which certificates expire next month?", "issue a 90-day certificate for api.example.com".

The endpoint runs inside the CertVault server, keeps no session (any replica can answer), and acts as the owner of an API token, under the same rules as the REST API.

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

## Connecting a client

In the web UI, open **Account → API & integrations → Connect AI clients**:

1. **Create MCP token** creates a token named `MCP · <date>`, valid for 90 days, with the `read` scope and the `mcp` permission. The value is shown once.
2. Choose the client. The configuration is filled in with the endpoint and the new token; copy it.

To let the AI issue certificates, edit the token in the list above the panel: add the `write` scope (or only `ssl:issue`, `ssl:renew`…), and `ssl:privkey` if it may hand out private key links.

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

`"oauth": false` matters: OpenCode tries OAuth on remote servers by default, and CertVault uses API tokens.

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
- Creating the link (`SSL_PRIVKEY_LINK`) and downloading the key (`SSL_PRIVKEY_EXPORT`) are both audited.

## Security notes

- The endpoint accepts API tokens with the `mcp` permission only. The `mcp` permission must be selected explicitly. Sign-in sessions are refused, as are requests carrying an `Origin` header, which blocks browser pages from driving the endpoint.
- A read-only token cannot change anything. Narrow tokens down with permissions, set an expiry, and rotate or revoke a token from *Account → API & integrations* when a device is lost.
- Changes made through MCP are audited with the client `MCP`, the token, and the client's name (the client info sent with each request in the `modern` protocol, otherwise the `User-Agent`). Superadmins can filter the audit log by client. Read-only tool calls are not audited. The Prometheus counter `certvault_mcp_calls_total{tool,outcome}` counts every call.
- Rate limits are counted in memory on each replica. They stop a runaway agent; they are not a security boundary.

## Protocols

`stateless` serves the session-less Streamable HTTP transport of the MCP 2025 revisions, which current clients use. `modern` serves the 2026-07-28 revision: no initialization handshake, and client information comes with every request. Only switch to `modern` when your clients support it. Both protocols serve the same tools and prompts.
