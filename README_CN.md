<div align="center">

<img src="docs/img/Logo.svg" width="320" alt="CertVault">

**自己运行证书颁发机构，让整个团队在网页上申请和管理证书。**

[![Release](https://img.shields.io/github/v/release/gregPerlinLi/CertVault)](https://github.com/gregPerlinLi/CertVault/releases)
[![CI](https://img.shields.io/github/actions/workflow/status/gregPerlinLi/CertVault/backend-ci.yaml?branch=dev)](https://github.com/gregPerlinLi/CertVault/actions/workflows/backend-ci.yaml)
[![License](https://img.shields.io/github/license/gregPerlinLi/CertVault)](LICENSE)

**中文** · [English](README.md)

[快速开始](#快速开始) · [使用文档](https://github.com/gregPerlinLi/CertVault/wiki/Home-CN) · [命令行工具](https://github.com/gregPerlinLi/CertVaultCLI/blob/main/README_CN.md) · [更新日志](CHANGELOG_CN.md)

</div>

<picture>
  <source media="(prefers-color-scheme: light)" srcset="docs/img/readme/dashboard-light.zh.webp">
  <img src="docs/img/readme/dashboard.zh.webp" alt="仪表盘，包含信任星图和到期跑道">
</picture>

CertVault 是一个自托管的私有 PKI，适合内部服务、测试环境和设备。管理员创建或导入 CA，并决定谁可以使用；用户自己申请、续期和导出 SSL 证书，可以用网页、终端、API 或 AI 客户端。

## 功能

- **证书**：申请、续期、吊销，导出为 PEM、DER、PFX 或 Apple 描述文件，支持 RSA、EC 和 Ed25519 密钥。
- **CA**：创建根 CA 和中间 CA，导入已有的 CA，发布吊销列表，并可通过交叉签发更换根证书。
- **权限**：三种角色，用户只能用绑定给自己的 CA 签发证书。
- **登录**：密码、通行密钥，以及 OIDC 第三方登录。
- **私钥**：在数据库中加密保存，从网页导出时需要账户密码或通行密钥。
- **审计**：记录变更、私钥导出和登录。
- **自动化**：可在服务器上自动续期的[命令行工具](https://github.com/gregPerlinLi/CertVaultCLI/blob/main/README_CN.md)、可细分令牌权限的 REST API，以及供 AI 客户端使用的 MCP。
- **运维**：支持 Docker 和 Kubernetes、PostgreSQL 和 MySQL，提供健康检查和 Prometheus 指标。
- **界面**：中文和英文，浅色和深色，电脑和手机都能用。

## 截图

| 证书列表 | 证书链 |
|---|---|
| ![SSL 证书列表，显示状态和到期时间](docs/img/readme/certificates.zh.webp) | ![证书到根证书的完整信任链](docs/img/readme/chain.zh.webp) |
| **命令面板**（`Ctrl+K` / `⌘K`） | **AI 客户端（MCP）** |
| ![命令面板，搜索到几张证书](docs/img/readme/palette.zh.webp) | ![连接 AI 客户端](docs/img/readme/mcp.zh.webp) |

截图中的数据均为虚构。

## 快速开始

以下步骤在你自己的电脑上运行 CertVault 和 PostgreSQL，需要 Docker（含 Compose）和 OpenSSL。

1. 在空目录中把以下内容保存为 `compose.yaml`：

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

2. 在同一目录中生成密钥和密码：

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

3. 启动，并查看密码：

   ```bash
   docker compose up -d
   grep SUPERADMIN_PASSWORD .env
   ```

4. 等待几秒后打开 <http://localhost:1888>，用 `superadmin` 登录。如果页面还打不开，可以用 `docker compose logs -f certvault` 查看进度，出现 `Started CertVaultApplication` 就表示已启动。

> [!IMPORTANT]
> 请把 `rsa.key` 另外备份一份。数据库中的所有私钥都用它加密，丢失后无法恢复。

接下来可以[创建 CA 并签发第一张证书](https://github.com/gregPerlinLi/CertVault/wiki/Quick-Start-CN)。正式使用时请启用 HTTPS，并按照 [Docker](https://github.com/gregPerlinLi/CertVault/wiki/Deployment-Docker-CN) 或 [Kubernetes](https://github.com/gregPerlinLi/CertVault/wiki/Deployment-Kubernetes-CN) 部署指南操作。

## 终端、脚本和 CI

[CertVault CLI](https://github.com/gregPerlinLi/CertVaultCLI/blob/main/README_CN.md)（`cvcli`）既有终端界面，也有适合脚本的命令，还能在服务器上自动续期证书并重载服务。

```bash
curl -fsSL https://raw.githubusercontent.com/gregPerlinLi/CertVaultCLI/main/install.sh | sh
cvcli login https://certvault.example.com
cvcli cert list
```

CLI 可以通过浏览器或 API 令牌登录。使用浏览器登录时，服务器需要设置 `OAUTH_SERVER_ENABLED=true` 并使用 HTTPS 地址。

## AI 客户端

在服务器上启用 MCP 后，OpenCode、Codex、Claude、Cursor 和 VS Code 可以查询、签发和续期证书。它们只有你允许的权限，也看不到私钥。详见 [AI 客户端（MCP）](https://github.com/gregPerlinLi/CertVault/wiki/MCP-CN)。

## 文档

| 你想做什么 | 阅读 |
|---|---|
| 了解 CA、证书链、绑定和角色 | [基本概念](https://github.com/gregPerlinLi/CertVault/wiki/Concepts-CN) |
| 在服务器和设备上安装证书 | [导出与安装](https://github.com/gregPerlinLi/CertVault/wiki/Export-and-Install-CN) |
| 使用命令行 | [CertVault CLI](https://github.com/gregPerlinLi/CertVault/wiki/CLI-CN) |
| 调用 API | [REST API](https://github.com/gregPerlinLi/CertVault/wiki/REST-API-CN) |
| 查找配置项 | [配置参考](https://github.com/gregPerlinLi/CertVault/wiki/Configuration-CN) |
| 备份或升级 | [备份与升级](https://github.com/gregPerlinLi/CertVault/wiki/Backup-and-Upgrade-CN) |
| 解决问题 | [故障排查](https://github.com/gregPerlinLi/CertVault/wiki/Troubleshooting-CN) |

## 从源码构建

需要 JDK 25、Maven、Node.js 22 或更高版本，以及 pnpm。

```bash
git clone https://github.com/gregPerlinLi/CertVault.git
cd CertVault
make    # 生成 certvault.jar
```

服务端使用 Java 和 Spring Boot，网页使用 TypeScript、Vue 和 PrimeVue。

## 参与贡献

欢迎反馈问题和提交 Pull Request，请先阅读[贡献指南](CONTRIBUTING.md)和[行为准则](CODE_OF_CONDUCT.md)。发现安全漏洞时，请按 [SECURITY.md](SECURITY.md) 中的方式报告，不要公开提交 Issue。

相关项目：[CertVault CLI](https://github.com/gregPerlinLi/CertVaultCLI/blob/main/README_CN.md) · [Helm Chart](https://github.com/gregPerlinLi/certvault-charts) · [API 文档](https://gregperlinli.github.io/certvault-api-doc/)

## 许可证

[Apache License 2.0](LICENSE)
