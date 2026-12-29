# 连接 AI 客户端（MCP）

[English](MCP.md)

CertVault 在 `/mcp` 提供 [Model Context Protocol](https://modelcontextprotocol.io) 端点。OpenCode、Codex、Claude Code、Claude Desktop、Cursor、VS Code 等 AI 客户端可以用它以自然语言查询、签发和续期 SSL 证书，例如“下个月有哪些证书到期？”“给 api.example.com 签一张 90 天的证书”。

端点内嵌在 CertVault 服务中，不保存会话，任何副本都能处理请求。它以授权用户的身份工作（通过 OAuth 登录或 API 令牌），规则与 REST API 相同。

## 开启

MCP 默认关闭，通过以下配置开启：

| 环境变量 | 默认值 | 说明 |
|---|---|---|
| `MCP_ENABLED` | `false` | 在 `/mcp` 提供端点 |
| `MCP_PROTOCOL` | `stateless` | `stateless`：MCP 2025 系列版本，目前的客户端都使用它；`modern`：2026-07-28 新版协议 |
| `MCP_RATE_LIMIT_PER_MINUTE` | `60` | 每个令牌每分钟的请求数，按副本分别计算（`0` 为不限） |
| `MCP_ISSUE_RATE_LIMIT_PER_MINUTE` | `10` | 每个令牌每分钟签发或续期的证书数，按副本分别计算 |
| `MCP_PRIVKEY_LINK_TTL` | `10m` | 一次性私钥下载链接的有效期 |
| `MCP_REQUEST_STATE_SECRET` | 空 | 仅 `modern`：至少 32 字节，各副本必须相同 |

使用 Helm 时，设置 `mcp.enabled: true` 及其他 `mcp.*` 配置（见 Chart 的 README）；`mcp.requestStateSecret` 保存在 Secret 中。

请把 `SERVER_BASE_URL` 设为对外地址：交给 AI 的私钥下载链接会指向这个地址。

端点必须能在网页界面所在主机的 `/mcp` 路径访问。如果反向代理只转发了 `/api`，需要同时转发 `/mcp`，并关闭响应缓冲（nginx 中为 `proxy_buffering off`），因为响应可能以流的方式返回。

### OAuth 登录

开启 OAuth 服务后，客户端会打开浏览器，由用户登录并选择权限，不需要创建和复制令牌。默认关闭：

| 环境变量 | 默认值 | Helm 配置 | 说明 |
|---|---|---|---|
| `OAUTH_SERVER_ENABLED` | `false` | `oauthServer.enabled` | 在 `/oauth/*` 提供授权服务器 |
| `OAUTH_ACCESS_TOKEN_TTL` | `1h` | `oauthServer.accessTokenTtl` | 访问令牌的有效期 |
| `OAUTH_REFRESH_TOKEN_TTL` | `30d` | `oauthServer.refreshTokenTtl` | 应用超过这段时间未使用，需要重新授权 |
| `OAUTH_CIMD_ENABLED` | `true` | `oauthServer.cimd.enabled` | 接受以 https 地址标识的客户端（Client ID Metadata Documents） |
| `OAUTH_CIMD_ALLOWED_HOSTS` | 空 | `oauthServer.cimd.allowedHosts` | 允许读取元数据文档的主机，子域名写作 `*.example.com`；为空则允许任何公网主机 |
| `OAUTH_DCR_ENABLED` | `true` | `oauthServer.dcr.enabled` | 允许客户端自行注册（Dynamic Client Registration） |

- `SERVER_BASE_URL` 必须是不带路径的对外 **https** 地址（仅 localhost 可用 http），否则服务无法启动。它是令牌的签发者，令牌也与它绑定；修改后所有应用都要重新授权。
- 反向代理除 `/api` 和网页界面外，还要转发 `/mcp`、`/oauth` 和 `/.well-known`。如果代理自己处理 `/.well-known/acme-challenge`，请转发 `/.well-known` 下的其余路径。
- 使用 CIMD 时，服务器需要访问客户端的网站来读取元数据文档，例如 Claude Code 对应 `claude.ai`，Codex 对应 `chatgpt.com`。服务器直接连接，不使用 `https_proxy` 等代理变量。如果服务器无法访问这些网站（没有外网，或所在地区受限，例如中国大陆），请设置 `OAUTH_CIMD_ENABLED=false`，客户端会改用 DCR。否则登录会停在“无法处理授权请求”，服务器日志中会出现 `OAuth client metadata … not usable`。

## 连接客户端

网页界面的 **我的账户 → API 与集成 → 连接 AI 客户端** 会给出适用于当前服务器的配置。

### 使用 OAuth

添加服务器时不需要任何令牌，添加后登录即可：

| 客户端 | 配置 | 登录方式 |
|---|---|---|
| OpenCode | 在 `mcp.servers` 下添加 `"certvault": { "type": "remote", "url": "https://certvault.example.com/mcp" }` | `opencode mcp auth certvault`，或 `/mcps` |
| Codex | `[mcp_servers.certvault]`，设置 `url = "https://certvault.example.com/mcp"` | `codex mcp login certvault` |
| Claude Code | `claude mcp add --transport http certvault https://certvault.example.com/mcp` | 输入 `/mcp`，选择 certvault |
| Cursor、VS Code | 只填 `url`（VS Code 还需 `"type": "http"`） | 按客户端提示登录 |
| Claude Desktop | 命令为 `npx -y mcp-remote https://certvault.example.com/mcp` | 启动时打开浏览器 |

授权页会显示应用名称、授权结果发往哪里，以及它申请的权限。默认只勾选只读权限；如果要让 AI 签发、续期或生成私钥下载链接，请自行勾选。应用名称由应用自己填写，因此标为“未验证”。只有在你刚刚发起连接时才应同意。

已授权的应用列在 **API 与集成 → 已授权的应用** 中，撤销后立即失效。如需调整权限，请在客户端重新登录。

### 使用 API 令牌

适用于自动化、不支持 OAuth 的客户端，或未开启 OAuth 服务的服务器。在面板中选择 **API 令牌**：

1. 点击 **创建 MCP 令牌**，会创建一个名为 `MCP · <日期>` 的令牌：有效期 90 天，权限为 `read` 范围加 `mcp` 权限。令牌值只显示一次。
2. 选择客户端。配置中会自动填好端点地址和新令牌，复制即可。

如果要让 AI 签发证书，在面板下方的令牌列表中编辑该令牌：加上 `write` 范围（或只勾选 `ssl:issue`、`ssl:renew` 等）。如果允许它生成私钥下载链接，再加上 `ssl:privkey`。

各客户端的配置如下，以 `https://certvault.example.com` 为例：

**OpenCode**（项目中的 `opencode.json`，或全局的 `~/.config/opencode/opencode.json`）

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

注意 `"oauth": false`：OpenCode 默认对远程服务器使用 OAuth，加上这一项才会使用令牌。

**Codex**（`~/.codex/config.toml`，CLI、IDE 插件和桌面应用共用）

```toml
[mcp_servers.certvault]
url = "https://certvault.example.com/mcp"
http_headers = { "Authorization" = "Bearer cvt_..." }
```

如果不想把令牌写进文件，可以改用 `bearer_token_env_var = "CERTVAULT_TOKEN"`，从环境变量读取。

**Claude Code**

```bash
claude mcp add --transport http certvault https://certvault.example.com/mcp \
  --header "Authorization: Bearer cvt_..."
```

**Cursor**（`~/.cursor/mcp.json`）与 **VS Code**（`.vscode/mcp.json`，改用 `"servers"`，并加上 `"type": "http"`）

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

**Claude Desktop** 通过 `mcp-remote` 连接远程服务器（需要 Node.js）：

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

## 工具

客户端只能看到令牌有权调用的工具。所有工具都只处理令牌所属用户的证书，归属规则与网页界面相同（管理员还能看到其 CA 签发的证书）。

| 工具 | 所需权限 | 作用 |
|---|---|---|
| `whoami` | `mcp` | 当前账户、角色和令牌权限 |
| `list_ssl_certs` | `ssl:read` | 搜索证书（每页 20 条，最多 100 条），只返回摘要 |
| `get_ssl_cert` | `ssl:read` | 证书详情、X.509 解析结果、吊销状态、含证书链的 PEM |
| `list_expiring_certs` | `ssl:read` | N 天内到期的证书，按到期时间先后排列 |
| `list_cas` / `get_ca` | `ca:read` | 可用于签发的 CA 及其 PEM |
| `issue_ssl_cert` | `ssl:issue` | 签发证书；未填写的主题字段取自 CA |
| `renew_ssl_cert` | `ssl:renew` | 使用同一私钥续期，可同时吊销旧版本 |
| `update_ssl_comment` | `ssl:comment` | 修改证书备注 |
| `create_privkey_link` | `ssl:privkey` | 生成一次性私钥下载链接（见下文） |
| `inspect_cert` | `tools` | 解析证书、证书链、私钥或 PFX；不返回私钥内容 |
| `convert_cert` | `tools` | 证书在 PEM 和 DER 之间转换（不处理私钥） |

吊销、删除证书，以及 CA、用户、绑定等管理功能，不通过 MCP 提供。

工具都带有标准提示（`readOnlyHint`、`destructiveHint`），客户端在签发或续期前会请用户确认。

## 提示词

| 提示词 | 用途 |
|---|---|
| `expiry_review` | 巡检 N 天内到期的证书，制定续期计划 |
| `deploy_cert` | 生成 nginx、Apache、Caddy、Kubernetes、IIS 等的部署步骤 |
| `diagnose_cert` | 解释 TLS 或证书错误并给出修复方法 |
| `issue_wizard` | 引导完成签发：选择 CA、填写名称、设置有效期 |

提示词用英文编写，并要求模型按用户使用的语言回答。

## 私钥

私钥永远不经过 MCP，否则模型服务商就能看到它。AI 签发或续期证书后，返回结果中只有证书。如果令牌有 `ssl:privkey` 权限，结果中还会附带一个**一次性链接** `https://certvault.example.com/dashboard/privkey/<ticket>`：

- 链接打开的是网页界面中的一个页面。令牌所属用户登录后，可以下载 PEM 私钥，或带密码的 PFX。
- 链接只能使用一次，在 `MCP_PRIVKEY_LINK_TTL` 后过期；其他账户和 API 令牌都无法使用它。
- 如果 AI 能在需要私钥的机器上运行命令，工具会建议改用 CertVault CLI 的 `cvcli cert export`：你在网页的“CLI 请求”中批准，私钥直接写入文件。如果没有安装 CLI，工具会要求 AI 先征得你的同意再安装，并询问是否同时安装 CLI 的 AI 技能（Skill）。
- 生成链接（`SSL_PRIVKEY_LINK`）和下载私钥（`SSL_PRIVKEY_EXPORT`）都会记入审计日志。

## 安全说明

- 端点只接受为 `/mcp` 签发的 OAuth 访问令牌，以及带 `mcp` 权限的 API 令牌（该权限必须单独勾选）。登录会话和带 `Origin` 请求头的请求都会被拒绝，这样网页就无法操控端点。
- 只读令牌不能修改任何内容。建议用细粒度权限收窄令牌并设置有效期；设备丢失时，可在“我的账户 → API 与集成”中轮换或吊销令牌。
- 通过 MCP 进行的修改都会记入审计日志，客户端记为 `MCP`，同时记录令牌和客户端名称（`modern` 协议下取自每次请求附带的客户端信息，否则取 `User-Agent`）。超级管理员可以按客户端筛选审计日志。只读工具的调用不记审计。Prometheus 计数器 `certvault_mcp_calls_total{tool,outcome}` 统计每次调用。
- OAuth 遵循 OAuth 2.1：必须使用 PKCE，令牌只保存哈希，刷新令牌只能使用一次。已被替换的刷新令牌再次出现时，整个授权会被撤销并记入审计（`OAUTH_REUSE`）。应用只能获得上述工具所需的权限，且不超过账户当前角色的权限。修改密码不会撤销应用；删除用户会撤销，超级管理员重置密码时也可以选择一并撤销。
- 超级管理员可以在“会话与令牌”中查看和撤销所有用户授权的应用。
- 限流在每个副本的内存中计数，用来防止 AI 失控反复调用，不作为安全边界。

## 协议

`stateless` 使用 MCP 2025 系列版本的无会话 Streamable HTTP 传输，目前的客户端都使用这一种。`modern` 使用 2026-07-28 新版协议：没有初始化握手，每次请求都附带客户端信息。只有在客户端已支持新版时才切换到 `modern`。两种协议提供的工具和提示词完全相同。
