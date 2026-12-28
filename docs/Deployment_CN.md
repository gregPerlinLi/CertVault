# 部署指南

> **中文 | [English](Deployment.md)**

---

## 1. JAR 包部署（原生 Java）

### 前提条件

- Java 25 JDK
- MySQL/PostgreSQL 数据库
- GeoLite2-City.mmdb（MaxMind IP 地理定位数据库）

### 操作步骤

#### 1. 从 GitHub 下载发布 JAR 包

[CertVault 发布版本](https://github.com/gregPerlinLi/CertVault/releases)

```bash
curl -L --output certvault.jar https://github.com/gregPerlinLi/CertVault/releases/latest/download/certvault.jar
```

#### 2. 准备配置文件

```bash
wget https://raw.githubusercontent.com/gregPerlinLi/CertVault/main/application.yml.example
cp application.yml.example application.yml
nano application.yml # 配置数据库和 RSA 密钥参数
```

#### 3. 作为 systemd 服务部署（Linux）

```bash
wget https://raw.githubusercontent.com/gregPerlinLi/CertVault/main/certvault.service
nano certvault.service # 修改服务名称等参数
sudo cp certvault.service /etc/systemd/system/
sudo systemctl --daemon-reload
sudo systemctl enable --now certvault
```

#### 4. 验证部署

```bash
curl -I http://localhost:1888/api/v1/
```

### 配置参数示例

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
      # 必填。支持 PEM（PKCS#1 或 PKCS#8）、Base64 编码的 PEM 文件或 Base64 DER
      private-key: changeme
      # 可选。未配置时由私钥自动推导
      # public-key: changeme
```

> **注意：** 不使用 Helm 部署时必须配置 RSA 加密私钥，并务必备份：私钥丢失后，已存储的私钥将无法解密。JWT 签名密钥（`auth.jwt.private-key`）为可选项，缺失时会生成临时密钥。详见[配置说明](Configuration_CN.md#2-密钥配置)。

---

## 2. Docker 部署

### 配置选项

- MySQL: `docker-compose-with-mysql.yml`
- PostgreSQL: `docker-compose-with-postgres.yml`
- 外部 MySQL: `docker-compose-with-external-mysql.yml`
- 外部 PostgreSQL: `docker-compose-with-external-postgres.yml`

### 操作步骤（以内置 PostgreSQL 为例）

#### 1. 克隆仓库

```bash
git clone https://github.com/gregPerlinLi/CertVault.git
cd CertVault/docker-compose
```

#### 2. 配置环境

```
bash
nano .env # 设置环境变量（RSA_PRIVATE_KEY 必填，RSA_PUBLIC_KEY 可选）
nano application.yml # 配置详细参数（如 OIDC）
```
#### 3. 启动服务

```bash
docker-compose -f docker-compose-with-postgres.yml up -d
```
#### 4. 验证部署

```bash
docker ps | grep cert-vault
curl -I http://localhost:1888/api/v1/
```

### 关键配置文件

- `docker-compose-with-postgres.yml`（默认）
- `GeoLite2-City.mmdb`（IP 地理定位必需）
- `application.yml`（其他详细配置）

---

## 3. Helm Chart 部署（Kubernetes）

### 前提条件

- Kubernetes 1.20+
- Helm 3.0+
- Persistent Volume 支持

### 操作步骤

#### 1. 添加 Helm 仓库

```bash
helm repo add certvault https://gregperlinli.github.io/certvault-charts
```

#### 2. 下载 Chart 包

```bash
helm pull certvault/certvault --untar
```

#### 3. 修改配置

```bash
cd certvault
nano values.yaml
```

#### 4. 部署

```bash
helm --namespace certvault \
--create-namespace \
upgrade --install \
certvault .
```

#### 5. 验证部署

```bash
curl -I http://svc-ip:1888/api/v1/
```

### 密钥

如果 `values.yaml` 中的 RSA 加密密钥（`encrypt.rsa.key.*`）和 JWT 签名密钥（`auth.jwt.*`）留空（或保持 `changeme`），Chart 会在安装时自动生成密钥，保存到名为 `<release fullname>-keys` 的 Secret 中。该 Secret 带有 `helm.sh/resource-policy: keep` 注解，升级时会复用其中的密钥。请保留并备份该 Secret：RSA 加密密钥一旦丢失，已存储的私钥将无法解密。

也可以自行提供密钥。私钥支持 PEM（PKCS#1 `BEGIN RSA PRIVATE KEY` 或 PKCS#8）、Base64 编码的 PEM 文件或 Base64 DER；公钥为可选项，未配置时由私钥自动推导。

```bash
# 发布名为 "certvault" 时 Secret 为 "certvault-cert-vault-keys"
kubectl -n certvault get secret certvault-cert-vault-keys -o yaml > certvault-keys-backup.yaml
```

### 配置选项

请参考：[CertVault Helm Chart | certvault-charts](https://gregperlinli.github.io/certvault-charts/)

---

## 4. 源码编译部署

### 前提条件

- JDK 25
- Node.js 18+
- Maven 3.8+
- NPM & PNPM 包管理器

### 操作步骤

#### 1. 克隆仓库

```bash
git clone https://github.com/gregPerlinLi/CertVault.git
cd CertVault
```

#### 2. 构建项目

```bash
make
```

#### 3. 部署

```bash
make install
```

---

## 通用环境参数

| 参数名称                  | 说明                          | 示例值                                                                     |
|--------------------------|-----------------------------|----------------------------------------------------------------------------|
| `DATABASE_TYPE`          | 数据库类型（mysql/postgresql） | `DATABASE_TYPE=postgresql`                                                |
| `DATABASE_URL`           | 数据库连接 URL                | `DATABASE_URL=jdbc:postgresql://127.0.0.1:5432/cert_vault?sslmode=disable`|
| `SUPERADMIN_PASSWORD`    | 初始超级管理员密码              | `SUPERADMIN_PASSWORD=admin123`                                            |
| `SPRING_PROFILES_ACTIVE` | 激活的环境配置文件              | `prod`/`dev`                                                              |
| `SPRING_SERVER_PORT`     | 服务监听端口                   | `SPRING_SERVER_PORT=1888`                                                 |
| `SPRING_RSA_PRIVATE_KEY` | RSA 加密私钥（非 Helm 部署必填；支持 PEM、Base64 PEM 或 Base64 DER） | `SPRING_RSA_PRIVATE_KEY="$(cat rsa.key)"`         |
| `SPRING_RSA_PUBLIC_KEY`  | RSA 加密公钥（可选，未配置时由私钥推导） | `SPRING_RSA_PUBLIC_KEY="$(cat rsa.pub)"`                                    |
| `AUTH_JWT_PRIVATE_KEY`   | JWT 签名私钥（可选，缺失时生成临时密钥） | `AUTH_JWT_PRIVATE_KEY="$(cat jwt.key)"`                                     |
| `AUTH_JWT_PUBLIC_KEY`    | JWT 签名公钥（可选，未配置时由私钥推导） | `AUTH_JWT_PUBLIC_KEY="$(cat jwt.pub)"`                                      |
| `SERVER_BASE_URL` | 用户在浏览器中访问的外部地址，必须是真实的公网地址 | `SERVER_BASE_URL=https://certvault.example.com` |
| `SERVER_FORWARD_HEADERS_STRATEGY` | `X-Forwarded-*` 信任策略：`native`（默认）、`framework`、`none` | `SERVER_FORWARD_HEADERS_STRATEGY=native` |
| `BRANDING_NAME` | 网页中显示的平台名称（默认 `CertVault`） | `BRANDING_NAME=示例证书平台` |
| `BRANDING_LOGO` | 平台 Logo：https 地址或 data URL（默认使用 CertVault 的 Logo） | `BRANDING_LOGO=https://example.com/logo.svg` |
| `PKI_BASE_URL` | AIA 中 CA 颁发者链接的基础地址（默认取 `SERVER_BASE_URL`，留空则不写） | `PKI_BASE_URL=http://pki.example.com` |
| `PKI_CRL_BASE_URL` | CRL 分发点基础地址（留空则不写 CDP） | `PKI_CRL_BASE_URL=http://pki.example.com` |
| `PKI_CRL_VALIDITY` | 每份 CRL 的有效期（默认 `7d`） | `PKI_CRL_VALIDITY=7d` |
| `PKI_PROFILE_IDENTIFIER` | Apple 描述文件标识前缀（默认取 `SERVER_BASE_URL` 主机名的反转） | `PKI_PROFILE_IDENTIFIER=cn.edu.gdut.nic.certvault` |
| `PKI_POLICY_OIDS / PKI_CPS_URL` | SSL 证书的证书策略与 CPS 地址 | `PKI_POLICY_OIDS=2.23.140.1.2.2` |
| `AUTH_SESSION_RETENTION_DAYS` | 已结束的登录会话保留天数，0 为永久保留（默认 90） | `AUTH_SESSION_RETENTION_DAYS=180` |
| `AUTH_PASSKEY_ENABLED` | 允许用户用通行密钥登录和确认敏感操作（默认 `true`） | `AUTH_PASSKEY_ENABLED=false` |
| `AUTH_PASSKEY_RP_ID` | 通行密钥所属的域名。更改后，已有的通行密钥全部失效（默认 `SERVER_BASE_URL` 的域名） | `AUTH_PASSKEY_RP_ID=example.com` |
| `AUTH_PASSKEY_RP_NAME` | 浏览器显示的名称（默认 `CertVault`） | `AUTH_PASSKEY_RP_NAME=CertVault` |
| `AUTH_PASSKEY_ORIGINS` | 允许使用通行密钥的网站来源，逗号分隔（默认 `SERVER_BASE_URL`） | `AUTH_PASSKEY_ORIGINS=https://cv.example.com` |
| `AUDIT_RETENTION_DAYS` | 审计日志保留天数，0 为永久保留（默认 180） | `AUDIT_RETENTION_DAYS=365` |
| `AUDIT_STDOUT` | 同时以 JSON 行输出审计日志到标准输出（默认 true） | `AUDIT_STDOUT=false` |
| `MCP_ENABLED` | 在 `/mcp` 为 AI 客户端提供 MCP 端点（默认 false，见 [MCP](MCP_CN.md)） | `MCP_ENABLED=true` |
| `MCP_PROTOCOL` | `stateless`（默认）或 `modern` | `MCP_PROTOCOL=stateless` |
| `MCP_RATE_LIMIT_PER_MINUTE / MCP_ISSUE_RATE_LIMIT_PER_MINUTE` | 每个令牌每分钟的 MCP 请求数 / 签发证书数（默认 60 / 10） | `MCP_RATE_LIMIT_PER_MINUTE=120` |
| `MCP_PRIVKEY_LINK_TTL` | 一次性私钥链接的有效期（默认 `10m`） | `MCP_PRIVKEY_LINK_TTL=15m` |
| `MCP_REQUEST_STATE_SECRET` | 仅 `modern`：至少 32 字节，各副本必须相同 | `MCP_REQUEST_STATE_SECRET="$(openssl rand -hex 32)"` |
| `OAUTH_SERVER_ENABLED` | 在 `/oauth/*` 提供 OAuth 2.1 授权服务器；`SERVER_BASE_URL` 必须是不带路径的 https 地址（默认 `false`） | `OAUTH_SERVER_ENABLED=true` |
| `OAUTH_ACCESS_TOKEN_TTL` | 访问令牌的有效期（默认 `1h`） | `OAUTH_ACCESS_TOKEN_TTL=30m` |
| `OAUTH_REFRESH_TOKEN_TTL` | 应用超过这段时间未使用，需要重新授权（默认 `30d`） | `OAUTH_REFRESH_TOKEN_TTL=7d` |
| `OAUTH_CIMD_ENABLED` | 接受以 https 地址标识的客户端，由服务器读取其元数据（需要访问外网）（默认 `true`） | `OAUTH_CIMD_ENABLED=false` |
| `OAUTH_CIMD_ALLOWED_HOSTS` | 允许读取元数据的主机，逗号分隔，子域名写作 `*.example.com`；为空则允许任何公网主机 | `OAUTH_CIMD_ALLOWED_HOSTS=claude.ai,*.example.com` |
| `OAUTH_DCR_ENABLED` | 允许客户端自行注册（Dynamic Client Registration）（默认 `true`） | `OAUTH_DCR_ENABLED=false` |

## 验证部署

部署完成后访问：

- 管理界面：`http://<host>:1888`
- 健康检查：`http://<host>:1999/actuator/health`
- Swagger API 文档：`http://<host>:1888/developer-api`

## 常见问题排查

- 数据库连接问题：检查环境变量和 `application.yml` 配置
- Docker 问题：检查 `docker-compose` 文件和 `application.yml`
- Helm 问题：执行 `helm -n certvault ls` 查看部署状态
- 日志获取方法：
  - JAR 包/源码部署：`journalctl -xeu certvault.service -f`
  - Docker 部署：`docker-compose logs -f`
  - Helm 部署：`kubectl -n certvault logs -f deployments/cert-vault`
