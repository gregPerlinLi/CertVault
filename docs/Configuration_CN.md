# 系统配置项说明

> **中文 | [English](Configuration.md)**

---

本文档详细说明CertVault系统的配置参数，按照功能模块进行分类说明。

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
> 使用 Helm Chart 部署时，`encrypt.rsa.key.*` 留空（或为 `changeme`）会由 Chart 在安装时自动生成，详见 [Helm 自动管理密钥](#4-helm-自动管理密钥)。

### 3. 认证配置

Web 端使用短期 JWT 访问令牌（通过 `Authorization: Bearer` 发送）和保存在 HttpOnly Cookie 中、每次使用都会轮换的刷新令牌。CLI 及自动化脚本使用个人 API Token（`cvt_...`），在“账户 → 安全”页面创建。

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
| `auth.oauth-success-redirect`         | URI  | 否        | `/`          | `AUTH_OAUTH_SUCCESS_REDIRECT`   | OIDC 登录完成后跳转的地址                                      |
| `auth.cors.allowed-origins`           | 列表   | 否        | 空            | `AUTH_CORS_ALLOWED_ORIGINS`     | 允许跨域调用 API 的来源，逗号分隔；为空则不启用 CORS                       |

> **注意：** 未配置 JWT 私钥时，启动时会生成临时密钥：每次重启所有用户都会被登出，多副本部署时副本之间也无法互相校验令牌。请单独生成一个密钥（不要复用 `encrypt.rsa.key`）：
>
> ```bash
> openssl genpkey -algorithm RSA -out jwt.key -pkeyopt rsa_keygen_bits:2048
> ```
>
> 只需配置私钥，公钥会由私钥推导。如仍需配置 `AUTH_JWT_PUBLIC_KEY`，可通过 `openssl rsa -in jwt.key -pubout -out jwt.pub` 导出。

### 4. Helm 自动管理密钥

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