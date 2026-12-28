# 系统配置项说明

> **中文 | [English](Configuration.md)**

---

本文档详细说明CertVault系统的配置参数，按照功能模块进行分类说明。

## 在网页中修改配置

超级管理员可以在“系统设置”页面修改其中的许多配置，保存时需用密码或通行密钥确认。修改不需要重启即可生效，其他副本约 10 秒内同步，并记入审计日志。

- 在网页中设置的值优先于环境变量和 Helm 配置。之后再改环境变量不会生效，除非先在该页面恢复为环境变量的值。
- 可在网页修改：平台名称与 Logo（`branding.*`）、会话有效期与历史（`auth.jwt.access-token-ttl`、`auth.refresh-token.ttl`、`auth.session.retention-days`）、`auth.passkey.*`、`audit.retention-days`、`audit.stdout`、`pki.*`、MCP 的频率限制与链接有效期，以及 OAuth 的有效期、DCR 和 CIMD 设置。
- 第三方登录（OIDC / OAuth2）也在该页面管理：可添加、修改、停用和删除提供商，并从签发者地址自动读取端点。修改来自环境变量或 Helm 的提供商后，以网页中的配置为准，可随时恢复。`ENABLE_OIDC=false` 只停用环境变量中的提供商。客户端密钥用 `encrypt.rsa.key` 加密保存，不会再显示。
- 其余配置只在启动时读取，仍需通过环境变量修改：数据库、密钥、`SERVER_BASE_URL`、CORS、Cookie，以及 `MCP_ENABLED` / `OAUTH_SERVER_ENABLED`。
- 如果某项设置导致无法登录，可从 `system_setting` 表中删除对应的行，约 10 秒内恢复为环境变量的值。

## 一、基础配置

| 配置项                       | 类型  | 必填 | 示例值          | 说明              | 环境变量                     |
|---------------------------|-----|----|--------------|-----------------|--------------------------|
| `spring.application.name` | 字符串 | 是  | `CertVault`  | Spring Boot应用名称 | 无                        |
| `spring.profiles.active`  | 字符串 | 是  | `prod`/`dev` | 激活的环境配置文件       | `SPRING_PROFILES_ACTIVE` |
| `server.port`             | 数字  | 否  | `1888`       | 服务监听端口          | `SPRING_SERVER_PORT`     |

## 二、数据库配置

### 1. MySQL配置

| 配置项                          | 类型       | 必填 | 示例值                                     | 说明      | 环境变量                         |
|------------------------------|----------|----|-----------------------------------------|---------|------------------------------|
| `spring.datasource.url`      | JDBC URL | 是  | `jdbc:mysql://localhost:3306/certvault` | 数据库连接地址 | `SPRING_DATASOURCE_URL`      |
| `spring.datasource.username` | 字符串      | 是  | `certvault`                             | 数据库用户名  | `SPRING_DATASOURCE_USERNAME` |
| `spring.datasource.password` | 字符串      | 是  | `your-mysql-password`                   | 数据库密码   | `SPRING_DATASOURCE_PASSWORD` |
| `DATABASE_TYPE`（决定 `spring.flyway.locations`） | 字符串 | 是 | `mysql` | 数据库类型：`mysql` 或 `postgresql` | `DATABASE_TYPE` |

### 2. PostgreSQL配置

| 配置项                          | 类型       | 必填 | 示例值                                          | 说明      | 环境变量                         |
|------------------------------|----------|----|----------------------------------------------|---------|------------------------------|
| `spring.datasource.url`      | JDBC URL | 是  | `jdbc:postgresql://localhost:5432/certvault` | 数据库连接地址 | `SPRING_DATASOURCE_URL`      |
| `spring.datasource.username` | 字符串      | 是  | `certvault`                                  | 数据库用户名  | `SPRING_DATASOURCE_USERNAME` |
| `spring.datasource.password` | 字符串      | 是  | `your-postgresql-password`                   | 数据库密码   | `SPRING_DATASOURCE_PASSWORD` |
| `DATABASE_TYPE`（决定 `spring.flyway.locations`） | 字符串 | 是 | `postgresql` | 数据库类型：`mysql` 或 `postgresql` | `DATABASE_TYPE` |

### 3. 数据库迁移

数据库结构由 [Flyway](https://documentation.red-gate.com/fd) 管理。带版本号的 SQL 迁移脚本位于
`server/src/main/resources/db/migration/<mysql|postgresql|h2>/`，启动时自动执行，已执行的版本记录在
`flyway_schema_history` 表中。

- **全新数据库**：从 `V1__baseline.sql` 开始依次执行全部迁移。
- **由 CertVault 3.2.x 及更早版本创建的数据库**（没有 `flyway_schema_history` 表）：首次启动时自动标记为 V1，
  再由 `V2`、`V3` 补建旧版本缺少的表和列，无需手动操作。和任何升级一样，升级前请先备份数据库。
- **多副本**：Flyway 会加数据库锁，只有一个副本执行迁移，其余副本等待。
- 数据库用户需要有建表、改表权限（MySQL 下 `V3` 还会创建一个临时存储过程）。

| 配置项                                 | 默认值    | 说明 |
|-------------------------------------|--------|----|
| `spring.flyway.baseline-on-migrate` | `true` | 自动接管没有迁移历史表的已有数据库 |
| `spring.flyway.clean-disabled`      | `true` | 禁止执行 `flyway clean`（会清空整个库） |
| `spring.flyway.validate-on-migrate` | `true` | 已执行过的迁移脚本被改动时拒绝启动 |

## 三、安全配置

### 1. OIDC认证

| 配置项                                                                                 | 类型  | 必填 | 示例值                                                     | 环境变量          | 说明         |
|-------------------------------------------------------------------------------------|-----|----|---------------------------------------------------------|---------------|------------|
| `spring.security.oauth2.client.registration.{oidc-id}.client-id`                    | 字符串 | 条件 | `cert-vault`                                            | 无             | 客户端ID      |
| `spring.security.oauth2.client.registration.{oidc-id}.client-secret`                | 字符串 | 条件 | `changeme`                                              | 无             | 客户端密钥      |
| `spring.security.oauth2.client.registration.{oidc-id}.scope`                        | 列表  | 否  | `openid,email,profile`                                  | 无             | 授权范围（逗号分隔） |
| `spring.security.oauth2.client.registration.{oidc-id}.redirect-uri`                 | URI | 条件 | `http://127.0.0.1:1888/api/v1/auth/oauth/callback/oidc` | 无             | OAuth回调地址  |
| `spring.security.oauth2.client.registration.{oidc-id}.authorization-grant-type`     | 字符串 | 否  | `authorization_code`                                    | 无             | 授权类型       |
| `spring.security.oauth2.client.registration.{oidc-id}.client-authentication-method` | 字符串 | 否  | `client_secret_basic`                                   | 无             | 客户端认证方法    |
| `spring.security.oauth2.client.provider.{oidc-id}.token-uri`                        | URI | 条件 | `https://127.0.0.1:8443/...`                            | 无             | OIDC令牌端点   |
| `spring.security.oauth2.client.provider.{oidc-id}.authorization-uri`                | URI | 条件 | `https://127.0.0.1:8443/...`                            | 无             | 授权端点       |
| `spring.security.oauth2.client.provider.{oidc-id}.user-info-uri`                    | URI | 条件 | `https://127.0.0.1:8443/...`                            | 无             | 用户信息端点     |
| `spring.security.oauth2.client.provider.{oidc-id}.jwk-set-uri`                      | URI | 条件 | `https://127.0.0.1:8443/...`                            | 无             | JWK集端点     |
| `spring.security.oauth2.client.provider.{oidc-id}.user-name-attribute`              | 字符串 | 否  | `preferred_username`                                    | 无             | 用户名属性（未配置时 OIDC 默认 `sub`，OAuth2 默认 `id`） |
| `oidc.enabled`                                                                      | 布尔值 | 否  | `true`                                                  | `ENABLE_OIDC` | 是否启用OIDC认证 |
| `oidc.providers.{oidc-id}.name`                                                     | 字符串 | 否  | `OpenID Connect`                                        | `无            | 认证提供商名称    |
| `oidc.providers.{oidc-id}.logo`                                                     | URI | 否  | `https://cdn.jsdelivr.net/...`                          | 无             | 提供商Logo地址  |

### 2. 密钥配置

RSA 密钥对用于加密存储敏感数据（如证书私钥）。

| 配置项                           | 类型    | 必填 | 示例值                                                       | 环境变量                     | 说明                                                                    |
|-------------------------------|-------|----|-----------------------------------------------------------|--------------------------|-----------------------------------------------------------------------|
| `encrypt.rsa.key.private-key` | PEM格式 | 是  | `MIICdwIBADANBgkqhkiG9w0BAQEFAASCAmEwggJdAgEAAoGBAKeP...` | `SPRING_RSA_PRIVATE_KEY` | RSA私钥，支持 PEM（PKCS#1 `BEGIN RSA PRIVATE KEY` 或 PKCS#8）、Base64 编码的 PEM 文件或 Base64 DER |
| `encrypt.rsa.key.public-key`  | PEM格式 | 否  | `MIGfMA0GCSqGSIb3DQEBAQUAA4GNADCBiQKBgQCnj...`            | `SPRING_RSA_PUBLIC_KEY`  | 对应的RSA公钥，未配置时由私钥自动推导                                                  |

> **警告：** 请务必备份 RSA 加密私钥。私钥丢失或被替换后，已存储的私钥将无法解密。
>
> 使用 Helm Chart 部署时，`encrypt.rsa.key.*` 留空（或为 `changeme`）会由 Chart 在安装时自动生成，详见 [Helm 自动管理密钥](#6-helm-自动管理密钥)。

### 3. 认证配置

Web 端使用短期 JWT 访问令牌（通过 `Authorization: Bearer` 发送）和保存在 HttpOnly Cookie 中、每次使用都会轮换的刷新令牌。CLI 及自动化脚本使用个人 API Token（`cvt_...`），在“账户 → API 与集成”页面创建。

API 令牌的权限分两级：

- **权限范围**（一级）：`read`（GET 请求）、`write`（修改类请求）、`admin`（使用所有者的管理员或超级管理员角色）。
- **细粒度权限**（二级，可选）用于收窄某个范围。某个范围不勾选任何二级权限时拥有该范围的全部权限；勾选后仅允许勾选的项目。例如 `read` + `write` 且只勾选 `ssl:issue`、`ssl:renew`，就能读取全部内容，但只能签发和续期 SSL 证书。

| 权限范围 | 细粒度权限 |
|-------|-------------|
| `read` | `profile:read`、`ssl:read`、`ca:read`、`audit:read`、`mcp` |
| `write` | `ssl:issue`、`ssl:renew`、`ssl:comment`、`ssl:revoke`、`ssl:delete`、`ssl:privkey`、`ssl:privkey:unattended`、`tools` |
| `admin` | `ca:view`、`ca:manage`、`ca:revoke`、`ca:privkey`、`ca:cross`、`binding`（管理员）；`users:manage`、`sessions:manage`、`audit:all`（超级管理员） |

导出私钥（`ssl:privkey`、`ca:privkey`）、交叉签发（`ca:cross`）和 `mcp`（连接 AI 客户端，见 [MCP](MCP_CN.md)）不包含在任何“全部”中，必须单独勾选；它们只增加权限，不会收窄令牌。令牌被收窄后，未被任何权限覆盖的接口一律拒绝。被拒绝的请求返回 403，并注明缺少的权限。`GET /api/v1/user/token/permissions` 可列出全部权限。3.5.0 之前创建的令牌没有细粒度权限，行为不变；但导出私钥需要新建带 `ssl:privkey` 或 `ca:privkey` 的令牌。

使用 `ssl:privkey` 时，每次导出仍需确认：提供账户密码，或在网页的“CLI 请求”中批准（CertVault CLI 使用这种方式）。`ssl:privkey:unattended` 用于 CI 和定时任务，两者都不需要，但只能导出令牌所有者自己的证书，管理员也不例外。它只能授予一年内到期的 API 令牌；创建、延长或轮换这类令牌需要密码或通行密钥。每次导出都会记入审计日志。

令牌创建后仍可在“账户 → API 与集成”或通过 API 修改（均需交互式登录，不能使用 API 令牌）：

- **有效期**：7、30、90 天、1 年、永不过期，或指定具体日期时间（`expiresAt`，最长 3650 天）。
- **编辑**（`PATCH /api/v1/user/token/{uuid}`）：名称、权限范围与细粒度权限、有效期。令牌值不变，新权限对下一次请求生效。
- **轮换**（`POST /api/v1/user/token/{uuid}/rotate`）：生成新的令牌值（只显示一次），旧值立即失效。名称和权限保持不变，有效期从现在起按原时长重新计算，也可在轮换时另选。已过期的令牌可通过轮换恢复使用；已吊销的令牌不能编辑或轮换。

编辑和轮换会记入审计 `TOKEN_UPDATE`、`TOKEN_ROTATE`。

| 配置项                                   | 类型   | 必填       | 默认值          | 环境变量                            | 说明                                                   |
|---------------------------------------|------|----------|--------------|---------------------------------|------------------------------------------------------|
| `auth.jwt.private-key`                | PEM  | 建议配置     | 无            | `AUTH_JWT_PRIVATE_KEY`          | 签发访问令牌的 RSA 私钥（PEM（PKCS#1 或 PKCS#8）、Base64 编码的 PEM 文件或 Base64 DER） |
| `auth.jwt.public-key`                 | PEM  | 否        | 无            | `AUTH_JWT_PUBLIC_KEY`           | 对应的 RSA 公钥，未配置时由私钥自动推导                               |
| `auth.jwt.issuer`                     | 字符串  | 否        | `certvault`  | `AUTH_JWT_ISSUER`               | 访问令牌签发者                                              |
| `auth.jwt.access-token-ttl`           | 时长   | 否        | `15m`        | `AUTH_ACCESS_TOKEN_TTL`         | 访问令牌有效期                                              |
| `auth.refresh-token.ttl`              | 时长   | 否        | `7d`         | `AUTH_REFRESH_TOKEN_TTL`        | 刷新令牌有效期（无操作时登录会话的保持时间）                               |
| `auth.refresh-token.cookie-name`      | 字符串  | 否        | `CV_REFRESH` | `AUTH_REFRESH_COOKIE_NAME`      | 刷新令牌 Cookie 名称                                       |
| `auth.refresh-token.cookie-secure`    | 布尔   | 否        | `true`       | `AUTH_REFRESH_COOKIE_SECURE`    | 仅通过 HTTPS 发送 Cookie，使用纯 HTTP 访问时需设为 `false`            |
| `auth.refresh-token.cookie-same-site` | 字符串  | 否        | `Strict`     | `AUTH_REFRESH_COOKIE_SAME_SITE` | Cookie 的 SameSite 属性                                  |
| `auth.session.retention-days`         | 整数   | 否        | `90`         | `AUTH_SESSION_RETENTION_DAYS`   | 已结束的登录会话保留天数，从登录时间算起；`0` 为永久保留。正在使用的会话不会删除 |
| `auth.passkey.enabled` | 布尔 | 否 | `true` | `AUTH_PASSKEY_ENABLED` | 允许用户用通行密钥登录和确认敏感操作，见下文 |
| `auth.passkey.rp-id` | 字符串 | 否 | `SERVER_BASE_URL` 的域名 | `AUTH_PASSKEY_RP_ID` | 通行密钥所属的域名。更改后，已有的通行密钥全部失效 |
| `auth.passkey.rp-name` | 字符串 | 否 | `CertVault` | `AUTH_PASSKEY_RP_NAME` | 浏览器显示的名称 |
| `auth.passkey.origins` | 列表 | 否 | `SERVER_BASE_URL` | `AUTH_PASSKEY_ORIGINS` | 允许使用通行密钥的网站来源，逗号分隔 |
| `auth.oauth-success-redirect`         | URI  | 否        | `/`          | `AUTH_OAUTH_SUCCESS_REDIRECT`   | OIDC 登录完成后跳转的地址                                      |
| `auth.cors.allowed-origins`           | 列表   | 否        | 空            | `AUTH_CORS_ALLOWED_ORIGINS`     | 允许跨域调用 API 的来源，逗号分隔；为空则不启用 CORS                       |

> **注意：** 未配置 JWT 私钥时，启动时会生成临时密钥：每次重启所有用户都会被登出，多副本部署时副本之间也无法互相校验令牌。请单独生成一个密钥（不要复用 `encrypt.rsa.key`）：
>
> ```bash
> openssl genpkey -algorithm RSA -out jwt.key -pkeyopt rsa_keygen_bits:2048
> ```
>
> 只需配置私钥，公钥会由私钥推导。如仍需配置 `AUTH_JWT_PUBLIC_KEY`，可通过 `openssl rsa -in jwt.key -pubout -out jwt.pub` 导出。

#### 通行密钥

用户在“个人资料”页面添加通行密钥。它可以代替密码登录，也可以在导出私钥、交叉签发 CA 和修改密码时代替账户密码。指纹和面容只留在设备上，服务器只保存公钥。

- 浏览器只允许在使用域名的 `https` 地址上使用通行密钥（开发时可用 `http://localhost`）。使用 IP 地址或 `http` 时，此功能会自动关闭，原因写在启动日志中。
- 通行密钥绑定域名。`SERVER_BASE_URL` 换成其他域名后，用户需要重新添加，请确保他们仍能用密码或 OIDC 登录。如果以后可能使用其他子域名，请一开始就把 `AUTH_PASSKEY_RP_ID` 设为上级域名。
- 用户丢失设备后，可用其他方式登录并移除对应的通行密钥。超级管理员重置密码时，可以同时移除该用户的全部通行密钥。
- API 令牌和 OAuth 应用不能使用通行密钥，需要确认的操作仍使用账户密码。

### 4. MCP（AI 客户端）

MCP 端点（`/mcp`）让 AI 客户端使用带 `mcp` 权限的 API 令牌访问 CertVault，默认关闭。工具、客户端配置和安全说明见 [MCP](MCP_CN.md)。

| 配置项 | 类型 | 必填 | 默认值 | 环境变量 | 说明 |
|---|---|---|---|---|---|
| `mcp.enabled` | 布尔 | 否 | `false` | `MCP_ENABLED` | 在 `/mcp` 提供 MCP 端点 |
| `mcp.protocol` | 字符串 | 否 | `stateless` | `MCP_PROTOCOL` | `stateless`（MCP 2025 系列版本）或 `modern`（2026-07-28 新版） |
| `mcp.rate-limit-per-minute` | 整数 | 否 | `60` | `MCP_RATE_LIMIT_PER_MINUTE` | 每个令牌每分钟的 MCP 请求数，按副本分别计算，`0` 为不限 |
| `mcp.issue-rate-limit-per-minute` | 整数 | 否 | `10` | `MCP_ISSUE_RATE_LIMIT_PER_MINUTE` | 每个令牌每分钟通过 MCP 签发或续期的证书数，按副本分别计算 |
| `mcp.privkey-link-ttl` | 时长 | 否 | `10m` | `MCP_PRIVKEY_LINK_TTL` | 一次性私钥下载链接的有效期（1 秒到 1 天） |
| `mcp.request-state-secret` | 字符串 | 多副本且为 `modern` 时必填 | 空 | `MCP_REQUEST_STATE_SECRET` | 用于新版协议多次往返状态的签名，至少 32 字节，各副本必须相同 |

使用 Helm 时，对应 `mcp.enabled`、`mcp.protocol`、`mcp.rateLimitPerMinute`、`mcp.issueRateLimitPerMinute`、`mcp.privkeyLinkTtl`、`mcp.requestStateSecret`（保存在 Secret 中）。

### 5. OAuth 服务（AI 客户端与 CLI）

让 AI 客户端和 CertVault CLI 通过浏览器登录，不必使用 API 令牌，默认关闭。它与 OIDC 登录无关：OIDC 登录时 CertVault 是客户端，这里 CertVault 是授权服务器。反向代理需要转发的路径和客户端配置见 [MCP](MCP_CN.md#oauth-登录)。

| 配置项 | 类型 | 必填 | 默认值 | 环境变量 | 说明 |
|---|---|---|---|---|---|
| `oauth-server.enabled` | 布尔 | 否 | `false` | `OAUTH_SERVER_ENABLED` | 在 `/oauth/*` 提供 OAuth 2.1 授权服务器；`SERVER_BASE_URL` 必须是不带路径的 https 地址 |
| `oauth-server.access-token-ttl` | 时长 | 否 | `1h` | `OAUTH_ACCESS_TOKEN_TTL` | 访问令牌的有效期 |
| `oauth-server.refresh-token-ttl` | 时长 | 否 | `30d` | `OAUTH_REFRESH_TOKEN_TTL` | 应用超过这段时间未使用，需要重新授权 |
| `oauth-server.cimd.enabled` | 布尔 | 否 | `true` | `OAUTH_CIMD_ENABLED` | 接受以 https 地址标识的客户端，由服务器读取其元数据（需要访问外网） |
| `oauth-server.cimd.allowed-hosts` | 列表 | 否 | 空 | `OAUTH_CIMD_ALLOWED_HOSTS` | 允许读取元数据的主机，逗号分隔，子域名写作 `*.example.com`；为空则允许任何公网主机 |
| `oauth-server.dcr.enabled` | 布尔 | 否 | `true` | `OAUTH_DCR_ENABLED` | 允许客户端自行注册（Dynamic Client Registration） |

使用 Helm 时，对应 `oauthServer.enabled`、`oauthServer.accessTokenTtl`、`oauthServer.refreshTokenTtl`、`oauthServer.cimd.enabled`、`oauthServer.cimd.allowedHosts`、`oauthServer.dcr.enabled`。

### 6. Helm 自动管理密钥

使用 Helm Chart 部署时，RSA 加密密钥（`encrypt.rsa.key.*`）和 JWT 签名密钥（`auth.jwt.*`）可以留空（或保持 `changeme`）。Chart 会在安装时自动生成密钥，并保存到名为 `<release fullname>-keys` 的 Secret 中。该 Secret 带有 `helm.sh/resource-policy: keep` 注解，执行 `helm uninstall` 后仍会保留，后续升级时会复用其中的密钥。

请保留并备份该 Secret：RSA 加密密钥一旦丢失，已存储的私钥将无法解密。不使用 Helm（Docker 或 JAR 部署）时，仍必须配置 RSA 加密私钥；JWT 密钥仍为可选（缺失时会生成临时密钥）。

## 四、其他配置

### 1. GeoIP配置

| 配置项               | 类型   | 必填 | 示例值                   | 环境变量              | 说明         |
|-------------------|------|----|-----------------------|-------------------|------------|
| `geoip.type`      | 字符串  | 否  | `ip-api.com`/`mmdb`   | `GEOIP_TYPE`      | IP定位类型     |
| `geoip.file-path` | 文件路径 | 条件 | `/GeoLite2-City.mmdb` | `GEOIP_FILE_PATH` | GeoIP数据库路径 |

### 2. 日志配置

| 配置项                                        | 类型  | 必填 | 示例值                           | 环境变量                                              | 说明           |
|--------------------------------------------|-----|----|-------------------------------|---------------------------------------------------|--------------|
| `logging.level.com.gregperlinli.certvault` | 字符串 | 否  | `debug`/`info`/`warn`/`error` | `SPRING_LOGGING_LEVEL_COM_GREGPERLINLI_CERTVAULT` | 模块日志级别       |
| `logging.level.org.springframework`        | 字符串 | 否  | `debug`/`info`/`warn`/`error` | `SPRING_LOGGING_LEVEL_ORG_SPRINGFRAMEWORK`        | Spring框架日志级别 |

### 3. 平台名称与 Logo

| 配置项 | 类型 | 必填 | 默认值 | 环境变量 | 说明 |
|---|---|---|---|---|---|
| `branding.name` | 字符串 | 否 | `CertVault` | `BRANDING_NAME` | 显示在登录页、侧边栏和浏览器标签页，最多 40 个字符 |
| `branding.logo` | 字符串 | 否 | 空 | `BRANDING_LOGO` | https 地址或 data URL（`data:image/…;base64,…`）。留空使用 CertVault 的 Logo，建议使用方形图片 |

使用 Helm 部署时，对应 `branding.name` 和 `branding.logo`。也可以在“系统设置”中上传不超过 40 KB 的图片。浏览器的通行密钥提示中显示的名称是另一项配置：`auth.passkey.rp-name`。

### 4. PKI 扩展与吊销

| 配置项                | 类型   | 必填 | 示例值                              | 环境变量               | 说明 |
|--------------------|------|----|----------------------------------|--------------------|----|
| `pki.base-url`     | URL  | 否  | `https://certvault.example.com`  | `PKI_BASE_URL`     | 签发证书中 CA 颁发者链接（AIA）的基础地址；默认取 `SERVER_BASE_URL`，置空则不写 AIA |
| `pki.policy-oids`  | 字符串  | 否  | `2.23.140.1.2.2`                 | `PKI_POLICY_OIDS`  | SSL 证书的证书策略 OID，逗号分隔 |
| `pki.cps-url`      | URL  | 否  | `https://example.com/cps`        | `PKI_CPS_URL`      | 作为策略限定符写入的 CPS 地址 |
| `pki.crl-base-url` | URL  | 否  | `http://pki.example.com`         | `PKI_CRL_BASE_URL` | 写入中间 CA 和 SSL 证书的 CRL 分发点（CDP）基础地址。留空则不写 CDP，但 CRL 照常发布 |
| `pki.crl-validity` | 时长   | 否  | `7d`                             | `PKI_CRL_VALIDITY` | 每份 CRL 的有效期（nextUpdate） |
| `pki.profile-identifier` | 字符串 | 否 | `cn.edu.gdut.nic.certvault` | `PKI_PROFILE_IDENTIFIER` | Apple 描述文件标识的反向域名前缀。留空则取 `SERVER_BASE_URL` 主机名的反转（`https://cv.example.com` 得到 `com.example.cv`），IP 地址时为 `com.certvault` |

使用 Helm 部署时，对应 `values.yaml` 中的 `pki.baseUrl`、`pki.policyOids`、`pki.cpsUrl`、`pki.crlBaseUrl`、`pki.crlValidity`、`pki.profileIdentifier`。

#### Apple 描述文件

导出对话框提供适用于 iPhone、iPad、Mac 的 `.mobileconfig` 描述文件：

- **信任 CA**：`GET /pki/ca/{caUuid}.mobileconfig`（公开）安装该 CA 及其所有上级 CA，对话框中会显示该链接的二维码。安装后需在 **设置 > 通用 > 关于本机 > 证书信任设置** 中开启完全信任，手动安装的根证书在此之前不会用于 TLS。
- **客户端证书**：SSL 证书和私钥（PKCS#12，可附带 CA 链），用于 mTLS。需要账户密码，记入审计 `SSL_PRIVKEY_EXPORT`。私钥密码在设备上安装时输入，不会写入描述文件。

Apple 设备不支持 Ed25519：iOS 能安装但只显示 OID `1.3.101.112`，且无法用于 TLS；macOS 无法导入。因此 Ed25519 证书链不提供描述文件（HTTP 422），需要 Apple 设备信任的场景请使用 RSA 或 EC 的 CA。客户端证书描述文件中的私钥按 `openssl pkcs12 -legacy` 方式加密（3DES 私钥、SHA-1 校验），这是 macOS 钥匙串唯一能导入的格式，请使用足够强的密码。在 Mac 上需在 **系统设置 > 通用 > 设备管理** 中确认安装；若浏览器仍不信任该 CA，在“钥匙串访问”中将其设为 **始终信任**。

描述文件未签名，安装时显示“未验证”。标识为 `<前缀>.ca.<uuid>` 或 `<前缀>.ssl.<uuid>`，重新安装会替换旧的描述文件。用户安装后请不要再修改 `pki.profile-identifier`。

#### 证书吊销（CRL）

在证书列表中可以吊销 SSL 证书和中间 CA。每个 CA 发布一份由自身私钥签名的完整 CRL，无需认证即可下载：

- `GET /pki/crl/{caUuid}.crl`：DER 格式（`application/pkix-crl`），即写入证书的地址
- `GET /pki/crl/{caUuid}.pem`：PEM 格式，供 nginx、Envoy、curl、OpenSSL 使用

每次吊销后立即重签 CRL；另有每小时任务在有效期剩余不足一半时重签，服务运行期间 CRL 不会过期。响应带 `ETag`/`Last-Modified`，`Cache-Control: max-age` 最长一小时。已删除的 CA 仍继续发布 CRL。根 CA 不能吊销，也不带 CDP。健康检查 `/actuator/health/crl`（管理端口）在某份 CRL 24 小时内即将过期时报告 DOWN。

吊销规则：

- 原因：未指定、私钥泄露、隶属关系变更、已被取代、停止运营、撤销授权（仅管理员）；CA 另有 CA 私钥泄露。
- 续期沿用原私钥，因此“私钥泄露”会吊销该证书的所有历史版本；其他原因可通过 `allVersions` 选择同样处理。
- 吊销中间 CA 会把它的所有版本列入上级 CA 的 CRL 并停用该 CA。它签发的证书不会逐张吊销，检查整条链的客户端同样会拒绝它们。
- 删除未过期的 SSL 证书时可选择同时吊销（停止运营）；续期时可选择吊销被替换的旧版本（已被取代）。

`PKI_CRL_BASE_URL` 会一直留在证书中直到证书过期，请使用稳定的域名，并通过普通 **http** 提供、不要重定向到 https。客户端下载 CRL 时还无法信任任何 TLS 证书，重定向或 TLS 失败都会导致吊销检查失败。配置之前签发的证书会在下次续期时补上 CDP。

依赖方使用 CRL：

```nginx
# nginx：客户端证书（mTLS）吊销检查；需在 nextUpdate 之前刷新文件
ssl_client_certificate /etc/nginx/ca-chain.pem;
ssl_verify_client on;
ssl_crl /etc/nginx/crl.pem;   # 链上所有 CRL 拼接成的 PEM
```

```shell
curl -o crl.pem https://certvault.example.com/pki/crl/<签发CA的UUID>.pem
curl -s https://certvault.example.com/pki/crl/<根CA的UUID>.pem >> crl.pem
openssl verify -crl_check_all -CAfile root.pem -untrusted intermediate.pem -CRLfile crl.pem server.pem
```

Envoy 在 `common_tls_context.validation_context.crl` 中使用同样拼接的 PEM。

## 配置示例

```yaml
# application.yml 示例
spring:
  application:
    name: CertVault
  profiles:
    active: prod
  datasource:
    url: jdbc:postgresql://localhost:5432/certvault
    username: certvault
    password: securepassword

# OIDC配置示例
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