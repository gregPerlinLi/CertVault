# CertVault 证书吊销（CRL / OCSP）调研报告

> 调研日期：2026-12-17。浏览器行为、CA/B Forum Baseline Requirements（下称 BR）、Let's Encrypt 状态等会随时间变化的内容，均以该日访问的页面为准，并已注明哪些是现状、哪些是历史。
> 未找到一手来源的说法标为「未能找到一手来源，待核实」。

## 结论

- **推荐方案 A：只做 CRL**。每个 CA 发布一份完整 CRL（full CRL，不分片、不用 delta），签发的证书写入 CRL Distribution Points（CDP）。OCSP 放到后续可选阶段。行业也在往这个方向走：BR 已把 CRL 改为必选、OCSP 改为可选（[BR §4.9.7、§7.1.2.11.2](https://cabforum.org/working-groups/server/baseline-requirements/requirements/)，ballot SC063 于 2024-03-15 生效）。Let's Encrypt 已于 2025-08-06 关闭 OCSP（[LE 2025-08-06](https://letsencrypt.org/2025/08/06/ocsp-service-has-reached-end-of-life/)）。
- **对私有根，吊销检查主要靠非浏览器客户端和 Windows**。Chrome 默认不做在线 OCSP/CRL 检查，要开启企业策略 `RequireOnlineRevocationChecksForLocalAnchors`，开启后是 hard-fail（[Chromium policy 定义](https://raw.githubusercontent.com/chromium/chromium/main/components/policy/resources/templates/policy_definitions/Miscellaneous/RequireOnlineRevocationChecksForLocalAnchors.yaml)）。Firefox 不下载 CRL（[Mozilla wiki](https://wiki.mozilla.org/CA/History_of_Revocation_Checking)）。Windows CryptoAPI 会按 AIA OCSP、CDP 的顺序取吊销信息（[Microsoft](https://learn.microsoft.com/en-us/previous-versions/windows/it-pro/windows-server-2008-R2-and-2008/ee619754(v=ws.10))）。OpenSSL、Java、nginx、Envoy 都支持 CRL，但大多要显式配置。Go 的 `crypto/x509` 完全不检查吊销（[Go 源码](https://raw.githubusercontent.com/golang/go/master/src/crypto/x509/verify.go)）。
- **多副本方案：CRL 落库**。新建 `crl` 表，存每个 CA 当前的 DER 和 `crl_number`。吊销后或临近 `nextUpdate` 时，用数据库条件更新（乐观锁）推进 CRL Number 并写入新 DER。所有副本读同一份字节，`ETag` 取 DER 的哈希。这样 CRL Number 单调递增，也不会出现多个副本各签一份内容不同的 CRL。
- **前置数据工作是必需的**：序列号要单独存一列，还要保留**历史序列号**。现在 `renewCert`/`renewCa` 会就地覆盖 `cert` 列，旧证书的序列号随之丢失，续期之前的证书就无法吊销。由于 schema 用 `create table if not exists` 初始化、没有迁移工具，建议**新建表**（`cert_serial`、`revocation`、`crl`），避免对老库执行 ALTER。
- **CDP 用 http 而不是 https**（BR 要求 CDP 只能用 http scheme，[BR §7.1.2.11.2](https://cabforum.org/working-groups/server/baseline-requirements/requirements/)），路径 `/pki/crl/{caUuid}.crl`，`Content-Type: application/pkix-crl`（[RFC 5280 §4.2.1.13](https://www.rfc-editor.org/rfc/rfc5280.txt)）。中间 CA 证书也要带 CDP，指向父 CA 的 CRL；根 CA 不带。
- **删除和吊销是两个动作**。建议删除**未过期**证书时默认同时吊销（可选 reason），否则被软删除的证书在客户端看来仍然有效。吊销 CA 默认不级联吊销其下级证书：CA 一旦被列入父 CA 的 CRL，整条链都会验证失败。
- **新增审计动作 `SSL_REVOKE`、`CA_REVOKE`**。权限沿用 `deleteCert`/`deleteCa` 的规则，`privilegeWithdrawn` 只给管理员用（参照 [BR §7.2.2](https://cabforum.org/working-groups/server/baseline-requirements/requirements/)）。
- **改造前签发的证书不带 CDP**，客户端自动发现不了 CRL。缓解办法：在 nginx/Envoy/OpenSSL 里直接配置 CRL 文件（CRL 按签发者覆盖，老证书的序列号同样会出现在里面），或者续期一次（续期会重新生成受管扩展）。

---

## 1. 机制与标准现状

### 1.1 机制一览

| 机制 | 规范 | 要点 |
|---|---|---|
| Full CRL | [RFC 5280 §5](https://www.rfc-editor.org/rfc/rfc5280.txt) | CRL 签发者 MUST 带 `cRLNumber`（§5.2.3，单调递增，同一 scope 下 thisUpdate 不同则编号必须不同，验证方需能处理 20 octets）、`authorityKeyIdentifier`（§5.2.1，MUST 用 key identifier 方式）、`nextUpdate`（§5.1.2.5）。条目要在证书过期后的至少一份定期 CRL 里仍然出现，之后才能删除（§3.3）。 |
| Delta CRL | RFC 5280 §5.2.4 | 必须同时发布对应的 base CRL，并与之共用编号序列（§5.2.3）。 |
| Issuing Distribution Point (IDP) | RFC 5280 §5.2.5 | **critical** 扩展。不支持它的实现 MUST 把 CRL 外的证书视为 unknown。用于分片、`onlyContainsCACerts`（ARL）、indirect CRL 等场景。 |
| OCSP | [RFC 6960](https://www.rfc-editor.org/rfc/rfc6960.txt)（已被 [RFC 9654](https://www.rfc-editor.org/rfc/rfc9654.txt) 更新 Nonce 部分） | GET 请求只用于编码后小于 255 字节的请求，POST 用 `application/ocsp-request`，响应用 `application/ocsp-response`（附录 A）。委托签名证书要带 `id-kp-OCSPSigning`，且 MUST 由同一 CA 直接签发（§4.2.2.2）。`id-pkix-ocsp-nocheck` 表示不检查 responder 证书本身的吊销状态（§4.2.2.2.1）。 |
| Lightweight OCSP | [RFC 9919](https://www.rfc-editor.org/rfc/rfc9919.txt)（2026-07 发布，**取代 RFC 5019**） | 255 字节以内客户端 MUST 用 GET（§6）。推荐用 SHA-256 计算 CertID。新 responder MUST 用 `byKey` ResponderID（§3.2.2）。HTTP 缓存头：`Last-modified`/`ETag`/`Expires`/`Cache-control: max-age, public, no-transform, must-revalidate`（§6）。 |
| OCSP Must-Staple | [RFC 7633](https://www.rfc-editor.org/rfc/rfc7633.txt) | TLS Feature 扩展，未附带 staple 时客户端直接失败。Let's Encrypt 认为它"未能获得广泛浏览器支持"，已于 2025-05-07 停止支持（[LE 2024-12-05](https://letsencrypt.org/2024/12/05/ending-ocsp/)）。 |
| 短期证书 / `noRevAvail` | [RFC 9608](https://www.rfc-editor.org/rfc/rfc9608.txt) | 定义 `noRevAvail` 扩展，声明 CA 不发布吊销信息，路径验证时跳过吊销检查。 |

### 1.2 CA/B Forum BR 现状（v2.3.2，2026-12-03）

来源：[BR 全文](https://cabforum.org/working-groups/server/baseline-requirements/requirements/)。BR 约束的是公开信任 CA，CertVault 不受约束，这里只作为参数参考。

- **SC063「Make OCSP optional, require CRLs」**：2023-08-17 通过，2024-03-15 生效（BR 修订表）。
- **§4.9.7**：CRL MUST 通过公开 HTTP URL 发布。签发终端证书的 CA 至少每 7 天（所有证书都带 AIA OCSP 时）或每 4 天（其他情况）更新一次，并在记录吊销后 24 小时内更新。签发 CA 证书的 CA 至少每 12 个月更新一次。
- **§7.2**：`nextUpdate` 对覆盖终端证书的 CRL 最多为 thisUpdate 后 10 天，其他 CRL 最多 12 个月。`CRLNumber` MUST 存在且严格递增。**禁止 indirect CRL**。只有分片 CRL 才 MUST 带 IDP。
- **§7.2.2 reasonCode**：可用值为 keyCompromise(1)、affiliationChanged(3)、superseded(4)、cessationOfOperation(5)、privilegeWithdrawn(9)。unspecified 用省略 reasonCode 表示。certificateHold(6) 禁止使用。给订户的工具默认应为"不提供原因"。privilegeWithdrawn 不应开放给订户自选。
- **§7.1.2.11.2 CDP**：中间 CA 证书 MUST 带。非短期且不带 AIA OCSP 的终端证书 MUST 带。根 CA SHOULD NOT 带。只允许一个 DistributionPoint，`reasons`/`cRLIssuer` MUST NOT 出现，URI scheme MUST 为 `http`。
- **§4.9.9 / §7.1.2.8 OCSP（可选）**：responder MUST 支持 GET。终端证书响应的有效期为 8 小时到 10 天。委托 responder 证书 MUST 带 `id-kp-OCSPSigning`、`id-pkix-ocsp-nocheck`，MUST NOT 带 CDP。
- **短期证书定义**：2026-03-15 起签发的证书，有效期 ≤ 7 天。
- Microsoft 根证书计划目前的要求是：终端证书带 AIA OCSP 和/或 CDP，二选一即可；不带 OCSP 时 CRL 文件应小于 10 MB（[Microsoft Trusted Root Program requirements](https://learn.microsoft.com/en-us/security/trusted-root/program-requirements)）。

### 1.3 Let's Encrypt 弃用 OCSP（行业信号）

| 日期 | 事件 | 来源 |
|---|---|---|
| 2022 | 开始提供 CRL | [LE 2024-07-23](https://letsencrypt.org/2024/07/23/replacing-ocsp-with-crls/) |
| 2024-07-23 | 宣布打算终止 OCSP，主要原因是隐私：OCSP 会把访问者 IP 和访问的站点暴露给 CA。另一个原因是降低运维复杂度 | 同上 |
| 2024-12-05 | 公布时间表 | [LE 2024-12-05](https://letsencrypt.org/2024/12/05/ending-ocsp/) |
| 2025-01-30 | 新 Must-Staple 请求失败（已有该类证书的账户除外） | 同上 |
| 2025-05-07 | 证书不再带 OCSP URL（此前已加入 CRL URL），Must-Staple 请求一律失败 | 同上 |
| 2025-08-06 | OCSP responder 下线，此后只通过 CRL 发布吊销信息（**现状**） | [LE 2025-08-06](https://letsencrypt.org/2025/08/06/ocsp-service-has-reached-end-of-life/) |

LE 提醒非浏览器场景（如 VPN）要确认软件在证书不带 OCSP URL 时也能正常工作，并指出大多数 OCSP 实现是 fail open 的（[LE 2024-07-23](https://letsencrypt.org/2024/07/23/replacing-ocsp-with-crls/)）。

## 2. 客户端实际行为（重点：私有根）

| 客户端 | 公网证书 | **私有根（CertVault 的情况）** | 来源 |
|---|---|---|---|
| Chrome | 主要靠 CRLSet（从 CCADB 披露的 CRL 等抓取的子集）。默认不做在线 OCSP/CRL 检查 | `EnableOnlineRevocationChecks` 默认关闭，开启后为 soft-fail（策略说明写着"no effective security benefit"）。`RequireOnlineRevocationChecksForLocalAnchors=true` 时，对本地安装的 CA 签发的证书强制检查，**取不到状态即视为已吊销（hard-fail）**，支持 Win/Linux/ChromeOS、Mac 109+、Android 160+ | [CRLSets](https://www.chromium.org/Home/chromium-security/crlsets/)、[policy: Require…LocalAnchors](https://raw.githubusercontent.com/chromium/chromium/main/components/policy/resources/templates/policy_definitions/Miscellaneous/RequireOnlineRevocationChecksForLocalAnchors.yaml)、[policy: EnableOnline…](https://raw.githubusercontent.com/chromium/chromium/main/components/policy/resources/templates/policy_definitions/Miscellaneous/EnableOnlineRevocationChecks.yaml) |
| Firefox | Firefox 137 起桌面端全面启用 CRLite（基于 CT 日志 + CA 的 CRL）。Firefox 142 起对 DV 证书停用 OCSP（**现状**） | CRLite 只覆盖 CT 日志中的证书，私有证书不在其中。Firefox 自 24 版起不再自动导入或更新 CRL，**不会使用 CDP**。不带吊销指针的企业 PKI 证书照常接受。`security.OCSP.enabled` 默认值 1（DV+EV 取 OCSP），超时 soft-fail，`security.OCSP.require` 可改为 hard-fail。**Firefox 142+ 对私有根证书是否仍发 OCSP 请求：未能找到一手来源，待核实** | [Mozilla Hacks 2025-08-19](https://hacks.mozilla.org/2025/08/crlite-fast-private-and-comprehensive-certificate-revocation-checking-in-firefox/)、[History of Revocation Checking](https://wiki.mozilla.org/CA/History_of_Revocation_Checking)、[Revocation Checking in Firefox](https://wiki.mozilla.org/CA/Revocation_Checking_in_Firefox)（最后编辑 2024-02-05，部分内容偏旧）、[Firefox 企业策略 preferences](https://firefox-admin-docs.mozilla.org/reference/policies/preferences) |
| Apple (iOS/macOS) | — | 部署文档的当前版本只写了"支持 OCSP"：遇到带 OCSP 的证书时，系统会定期验证。Security framework 的 API 提供 `kSecRevocationCRLMethod`/`kSecRevocationOCSPMethod`/`kSecRevocationRequirePositiveResponse`，默认优先 OCSP。MDM 的 CertificateRevocation payload 可以对指定 CA 开启吊销检查。**系统默认是否会抓取私有 PKI 的 CDP：未能找到一手来源，待核实**（Apple 开发者论坛有"iOS 从未支持 CRL"的说法，但页面有反爬验证，未能直接核实） | [Distribute certificates](https://support.apple.com/guide/deployment/distribute-certificates-depcdc9a6a3f/web)、[Revocation Policy Constants](https://developer.apple.com/documentation/security/revocation-policy-constants)、[Certificate Revocation payload](https://support.apple.com/guide/deployment/certificate-revocation-payload-settings-depe1368571f/web) |
| Windows CryptoAPI / Schannel | 按顺序使用 stapled OCSP → 缓存的 CRL → 组策略 OCSP URL → AIA OCSP → CDP。单个 URL 默认等待 15 秒，超时则报 offline | **私有根同样适用**（链构建不区分公网和私有根）。是否检查、是否 hard-fail 取决于调用方传入的 flag（`CERT_CHAIN_REVOCATION_CHECK_*`）。例如 curl 的 Schannel 后端要加 `--ssl-revoke-best-effort` 才会忽略"分发点缺失或离线"导致的失败，可见**默认会因为 CDP 不可达而失败** | [How Certificate Revocation Works](https://learn.microsoft.com/en-us/previous-versions/windows/it-pro/windows-server-2008-R2-and-2008/ee619754(v=ws.10))、[CertGetCertificateChain](https://learn.microsoft.com/en-us/windows/win32/api/wincrypt/nf-wincrypt-certgetcertificatechain)、[curl manpage](https://curl.se/docs/manpage.html) |
| OpenSSL | — | `-crl_check`/`-crl_check_all` 找不到有效 CRL 时**报错（hard-fail）**。`-crl_download` 按 CDP 下载。`-CRLfile` 指定本地文件 | [openssl-verification-options](https://docs.openssl.org/3.5/man1/openssl-verification-options/)、[openssl-verify](https://docs.openssl.org/master/man1/openssl-verify/) |
| Java (JDK 25) | — | JSSE 默认 `com.sun.net.ssl.checkRevocation=false`。按 CDP 取 CRL 需要 `com.sun.security.enableCRLDP=true`。`ocsp.enable` 默认 false，开启后优先 OCSP，出问题时回退到 CRL。`PKIXRevocationChecker` 支持 `PREFER_CRLS`、`NO_FALLBACK`、`SOFT_FAIL` | [JSSE Reference Guide](https://docs.oracle.com/en/java/javase/25/security/java-secure-socket-extension-jsse-reference-guide.html)、[PKI Programmer's Guide](https://docs.oracle.com/en/java/javase/25/security/java-pki-programmers-guide.html)、[PKIXRevocationChecker](https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/security/cert/PKIXRevocationChecker.html) |
| Go `crypto/x509` | — | `Certificate.Verify` 注释原文："WARNING: this function doesn't do any revocation checking"。可以用 `CreateRevocationList` 生成 CRL，但验证时要自己实现 | [verify.go](https://raw.githubusercontent.com/golang/go/master/src/crypto/x509/verify.go)、[x509.go](https://raw.githubusercontent.com/golang/go/master/src/crypto/x509/x509.go) |
| nginx | — | `ssl_crl file`：用于校验**客户端证书**的 PEM CRL 文件，中间 CA 的 CRL 放在同一个文件里。`ssl_ocsp on\|leaf`（1.19.0+）：在线校验客户端证书链，只支持 http responder | [ngx_http_ssl_module](https://nginx.org/en/docs/http/ngx_http_ssl_module.html) |
| curl | — | `--crlfile`（PEM）。`--cert-status` 要求 OCSP stapling，没有时失败（仅 OpenSSL/GnuTLS 后端） | [curl manpage](https://curl.se/docs/manpage.html) |
| Envoy | — | `CertificateValidationContext.crl`：PEM CRL。默认链上**每个 CA 都要提供 CRL**，否则验证失败，可以用 `only_verify_leaf_cert_crl` 放宽 | [Envoy common.proto](https://www.envoyproxy.io/docs/envoy/latest/api-v3/extensions/transport_sockets/tls/v3/common.proto) |
| Kubernetes API server | — | 文档原文："Kubernetes 1.38 does not support certificate revocation"，客户端证书一直有效到过期 | [K8s Authenticating](https://kubernetes.io/docs/reference/access-authn-authz/authentication/) |
| Istio | — | 未能找到一手来源，待核实 | — |

**对 CertVault 的含义**：

1. 私有 PKI 的吊销能否生效，取决于依赖方是否配置。浏览器场景基本只有 Windows（以及开启了策略的 Chrome）会去取 CDP。
2. 服务间 mTLS（nginx/Envoy）一般是**下载 CRL 文件后在本地配置**，所以稳定、可缓存的 CRL URL 比 OCSP 更实用。
3. Windows/Schannel 和开启了 Chrome 本地锚点策略的环境，在 CDP 不可达时可能 hard-fail。**CRL URL 的可用性直接影响业务可用性**，这是 CDP 设计的首要约束。

## 3. 方案对比

| 维度 | (A) 仅 CRL | (B) CRL + OCSP | (C) 仅 OCSP | (D) 短期证书、不吊销 |
|---|---|---|---|---|
| 私有 PKI 客户端兼容性 | Windows、OpenSSL、Java、nginx/Envoy/curl（文件方式）都能用。Firefox 不用 | 覆盖面最大，Apple 在线 OCSP、nginx `ssl_ocsp` 也能用 | nginx/Envoy/curl 的离线文件方式用不了。Windows 可用 | 不需要客户端支持。但 CertVault 目前是人工签发、人工部署，没有自动轮换（如 ACME） |
| 在本技术栈上的实现复杂度 | 低：`X509v2CRLBuilder` 加一个 GET 端点加一张表 | 高：还要 OCSP 请求解析、CertID 匹配（SHA-1/SHA-256）、responder 证书生命周期、POST 端点 | 中高 | 签发侧低，但要先做自动化续期（新功能） |
| 无状态 / 多副本 | 好：DER 落库，所有副本返回相同字节 | OCSP 可预生成或按需签名，按需签名每次都要解密 CA 私钥 | 同 B | 最好 |
| 可用性 / 延迟 | 可被 HTTP 缓存/CDN 缓存，客户端按 `nextUpdate` 本地缓存 | OCSP 每张证书一次请求，Firefox 测得 OCSP 中位数阻塞握手 100 ms（[Mozilla Hacks](https://hacks.mozilla.org/2025/08/crlite-fast-private-and-comprehensive-certificate-revocation-checking-in-firefox/)） | 同 B | 不依赖吊销服务 |
| 隐私 | 好，CA 看不到依赖方在访问哪个站点 | OCSP 会泄露访问信息（[LE](https://letsencrypt.org/2024/07/23/replacing-ocsp-with-crls/)），内网场景影响较小 | 同 B | 好 |
| 运维负担 | 低。只需监控 `nextUpdate` 不过期 | 高。LE 的原话是 OCSP "taken up considerable resources" | 中高 | 依赖自动化续期链路 |
| 安全性 | 吊销生效延迟 ≈ 客户端缓存周期（最长到 `nextUpdate`） | OCSP 时效更好，但 soft-fail 可被绕过（[Mozilla wiki Must-staple 一节](https://wiki.mozilla.org/CA/Revocation_Checking_in_Firefox)） | 同 B | 私钥泄露后最长暴露整个有效期 |

**CRL 形态的选择**：

- **Full CRL vs 分片 vs delta**：CertVault 一个 CA 下通常是几十到几千张证书，每条吊销记录只有几十字节，full CRL 很小，离 Microsoft 建议的 10 MB 上限差几个数量级。分片要带 critical 的 IDP（RFC 5280 §5.2.5 允许实现不支持它）。delta 必须同时维护 base CRL 和共用编号（§5.2.3、§5.2.4），而且 Firefox/Chrome 都不用它。**两者都不采用。**
- **签名者**：用 CA 自身的密钥直接签 CRL。BR §7.2 禁止 indirect CRL，委托 CRL 签名者也只会增加客户端兼容问题。现有 CA 证书的 KeyUsage 已经包含 `cRLSign`（见 `CaGenerator` 第 179–180、320–321 行）。Ed25519 CA 带 `cRLSign` 也符合 [RFC 8410 §5](https://www.rfc-editor.org/rfc/rfc8410.txt)。
- **预生成 vs 按请求生成**：推荐**预生成后落库**。每次请求都现签的问题有三个：要解密 CA 私钥；不同副本签出的 `thisUpdate`/签名不同（ECDSA/RSA-PSS 签名非确定性），破坏 ETag 和缓存；CRL Number 难以保证单调。
- **中间 CA 的吊销**：在父 CA 的 CRL 里列出中间 CA 证书的序列号即可。中间 CA 证书带 CDP 指向父 CA 的 CRL（BR §7.1.2.11.2）。不需要单独的 ARL（`onlyContainsCACerts` 要用到 IDP）。
- **改造前的证书**：不带 CDP 的证书，依赖方无法自动发现 CRL。但 CRL 按签发者覆盖，只要依赖方手动配置了该 CA 的 CRL 文件（nginx `ssl_crl`、Envoy `crl`、`openssl -CRLfile`、Windows 预先导入 CRL 到 CA store），这些证书照样能被拒绝。也可以通过续期补上 CDP。

## 4. CertVault 具体设计（推荐方案 A，OCSP 预留）

### 4.1 现状要点（读代码所得）

- 序列号来自 `BigInteger.probablePrime(128, …)`（`CaGenerator` 169/310 行、`SslCertGenerator` 262 行），没有单独存储，只存在于 PEM 中。
- `renewCert`（`CertificateServiceImpl` 第 411–417 行）和 `renewCa`（`CaServiceImpl` 第 598–604 行）都在**同一行上覆盖 `cert`**：生成新序列号、沿用原公钥。旧证书在库里消失，但在客户端仍然有效。
- 删除只设置 `deleted=1`。`PkiController` 对已删除的 CA 返回 404。
- schema 通过 `spring.sql.init` 执行 `schema-{platform}.sql`，全部是 `create table if not exists`，**没有迁移机制**，已有部署不会获得新加的列。
- `WebSecurityConfig` 第 88 行已对 `GET /pki/**` 放行。

### 4.2 数据模型（新建表，三种方言各写一份）

```sql
-- 每张签发过的证书（含续期前的历史版本），用于按序列号查找和以后 OCSP 判断 "unknown"
create table if not exists cert_serial (
    id           bigint auto_increment primary key,
    issuer_uuid  varchar(100) not null,         -- 签发 CA 的 UUID；自签根为自身
    serial_hex   varchar(64)  not null,         -- 小写 hex、无前导 00，与 CRL 中 serialNumber 一致
    target_type  varchar(10)  not null,         -- 'SSL' | 'CA'
    target_uuid  varchar(100) not null,         -- certificate.uuid / ca.uuid
    not_after    datetime     not null,
    issued_at    datetime(3)  not null,
    constraint cert_serial_uk unique (issuer_uuid, serial_hex),
    index cert_serial_target_idx (target_type, target_uuid)
);

create table if not exists revocation (
    id               bigint auto_increment primary key,
    issuer_uuid      varchar(100) not null,
    serial_hex       varchar(64)  not null,
    target_type      varchar(10)  not null,
    target_uuid      varchar(100) not null,
    reason           int          not null default 0,  -- RFC 5280 §5.3.1 CRLReason
    revoked_at       datetime(3)  not null,
    invalidity_date  datetime(3)  null,                -- RFC 5280 §5.3.2，仅 keyCompromise 时填写
    not_after        datetime     not null,            -- 决定何时可以从 CRL 移除
    revoked_by       int          null,
    constraint revocation_uk unique (issuer_uuid, serial_hex),
    index revocation_issuer_idx (issuer_uuid, not_after)
);

create table if not exists crl (
    issuer_uuid  varchar(100) not null primary key,
    crl_number   bigint       not null,
    this_update  datetime(3)  not null,
    next_update  datetime(3)  not null,
    der          mediumblob   not null,   -- PostgreSQL: bytea
    etag         varchar(80)  not null
);
```

- **回填**：启动时由 `SchedulerLock.runExclusively("cert-serial-backfill", …)` 扫描 `ca`/`certificate` 中现有的 PEM，写入 `cert_serial`（幂等，依赖唯一键）。已经被覆盖掉的历史序列号无法找回，要在文档里说明。
- 签发、续期、导入时在同一事务内插入 `cert_serial`。

### 4.3 签发扩展

- `PkiProperties` 新增 `crl-base-url`，默认取 `base-url`；若 `base-url` 是 https，建议另配一个 http 地址（BR 要求 CDP 用 http；RFC 5280 §3.3 指出 CRL 可以经由不受信任的通道分发）。
- `CertExtensions` 新增方法：

```java
public static void crlDistributionPoints(X509v3CertificateBuilder b, Options o, String issuerUuid) throws CertIOException {
    String url = o.crl(issuerUuid);            // base + "/pki/crl/{uuid}.crl"
    if (url == null) return;                   // 自签根（issuerUuid == null）不带 CDP
    GeneralNames gns = new GeneralNames(new GeneralName(GeneralName.uniformResourceIdentifier, url));
    b.addExtension(Extension.cRLDistributionPoints, false,
            new CRLDistPoint(new DistributionPoint[]{
                    new DistributionPoint(new DistributionPointName(gns), null, null)}));
}
```

  CDP 必须 non-critical：RFC 5280 §4.2.1.13 规定 SHOULD 非关键，而且有私有 PKI 因为把 CDP 标成 critical 导致 Firefox 拒绝证书的案例（[Bugzilla 1726496](https://bugzilla.mozilla.org/show_bug.cgi?id=1726496)）。
- `CertExtensions.managed()` 要加上 `Extension.cRLDistributionPoints`（以后还有 OCSP 的 AIA），否则续期时旧扩展会被原样复制，导致重复或 URL 不更新。
- 只有中间 CA 和终端证书带 CDP，根 CA 不带。

### 4.4 端点

| 方法与路径 | 说明 |
|---|---|
| `GET /pki/crl/{caUuid}.crl` | 返回 `crl.der`，`Content-Type: application/pkix-crl`，`ETag` 取 DER 的 SHA-256，支持 `If-None-Match` 返回 304（Spring `ResponseEntity.eTag()`，见 [Spring MVC HTTP Caching](https://docs.spring.io/spring-framework/reference/web/webmvc/mvc-caching.html)），`Last-Modified` 取 `this_update`，`Cache-Control: public, max-age=min(3600, nextUpdate-now)`。**已删除的 CA 仍然要返回 CRL**，直到其签发的证书全部过期（参照 BR §4.9.7 "MUST continue issuing CRLs"）。行不存在时现场生成一次（见 4.5）。 |
| `GET /pki/crl/{caUuid}.pem`（可选） | PEM 版本，方便直接给 nginx `ssl_crl`、Envoy、curl 使用（它们都要求 PEM）。 |
| `POST /api/v1/user/cert/ssl/{uuid}/revoke`、`POST /api/v1/admin/cert/ca/{uuid}/revoke` | body：`{reason, invalidityDate?}`，需要认证并记审计。 |
| 预留：`POST /pki/ocsp`、`GET /pki/ocsp/{base64}` | `application/ocsp-request` / `application/ocsp-response`。BR 要求 GET（RFC 9919 §6 规定小于 255 字节的请求用 GET）。 |

### 4.5 CRL 生成（多副本安全）

```
regenerate(caUuid):
  row = select * from crl where issuer_uuid=?
  entries = select * from revocation where issuer_uuid=? and not_after > now - nextUpdatePeriod
  n = (row == null ? 1 : row.crl_number + 1)
  der = build(ca, entries, thisUpdate=now, nextUpdate=now+P, crlNumber=n)
  if row == null: insert ... (唯一键冲突说明其他副本已插入 → 放弃，读最新)
  else: update crl set ...=?, crl_number=n where issuer_uuid=? and crl_number=row.crl_number
        (影响 0 行说明被其他副本抢先 → 放弃)
```

- **触发时机**：① 吊销事务提交后同步调用一次；② 定时任务 `SchedulerLock.runExclusively("crl-refresh", …)` 每小时检查一次，`next_update - now < P/2` 时重签；③ 读请求发现记录缺失时生成一次。
- **CRL Number** 来自数据库 CAS，严格递增，不依赖各副本时钟（满足 RFC 5280 §5.2.3 和 BR §7.2）。不要用时间戳，副本之间有时钟偏差。
- **建议周期 P**：终端证书 CA 取 7 天（BR 上限 10 天），重签阈值约 3.5 天。只签 CA 的根，BR 允许最长 12 个月，但 CertVault 的根同时也签终端证书，**统一用 7 天**更简单。
- **清理**：证书过期后，条目至少要在一份定期 CRL 中再出现一次（RFC 5280 §3.3），查询条件用 `not_after > now - P` 即可满足。
- **reasonCode = 0 时不写扩展**（RFC 5280 §5.3.1 SHOULD）。BC 的 `addCRLEntry(serial, date, 0)` 正好不会添加 reason 扩展（见 [V2TBSCertListGenerator](https://raw.githubusercontent.com/bcgit/bc-java/main/core/src/main/java/org/bouncycastle/asn1/x509/V2TBSCertListGenerator.java)）。

**Bouncy Castle（bcpkix 1.87，tag `r1rv87`）示例**：

```java
X509CertificateHolder caCert = CertUtils.parseCertificate(ca.getCert());
X509v2CRLBuilder b = new X509v2CRLBuilder(caCert.getSubject(), thisUpdate);   // issuer 与 CA subject 字节一致（BR §7.2）
b.setNextUpdate(nextUpdate);
b.addExtension(Extension.authorityKeyIdentifier, false,
        new JcaX509ExtensionUtils().createAuthorityKeyIdentifier(caCert.toASN1Structure().getSubjectPublicKeyInfo())); // RFC 5280 §5.2.1 MUST
b.addExtension(Extension.cRLNumber, false, new CRLNumber(BigInteger.valueOf(n)));
for (Revocation r : entries) {
    BigInteger serial = new BigInteger(r.getSerialHex(), 16);
    if (r.getInvalidityDate() != null) b.addCRLEntry(serial, r.revokedAt(), r.getReason(), r.invalidityDate());
    else b.addCRLEntry(serial, r.revokedAt(), r.getReason());                  // CRLReason.keyCompromise 等常量
}
ContentSigner signer = new JcaContentSignerBuilder(signerAlg(caKey)).build(caKey); // 复用 CaGenerator 的算法映射，Ed25519 用 "Ed25519"
byte[] der = b.build(signer).getEncoded();
```

- AKI 要与证书中的 AKI 保持一致：`CertExtensions.keyIdentifiers` 优先取签发者证书中的 SKI，CRL 也应该照这个规则取 SKI 值，而不是重新计算。
- API 出处：[X509v2CRLBuilder](https://github.com/bcgit/bc-java/blob/r1rv87/pkix/src/main/java/org/bouncycastle/cert/X509v2CRLBuilder.java)（`addCRLEntry(BigInteger, Date, int[, Date])`、`setNextUpdate`、`build(ContentSigner)`）、[JcaX509v2CRLBuilder](https://github.com/bcgit/bc-java/blob/r1rv87/pkix/src/main/java/org/bouncycastle/cert/jcajce/JcaX509v2CRLBuilder.java)（`(X509Certificate issuerCert, Date now)`）、[CRLReason](https://github.com/bcgit/bc-java/blob/r1rv87/core/src/main/java/org/bouncycastle/asn1/x509/CRLReason.java)、[CRLNumber](https://github.com/bcgit/bc-java/blob/r1rv87/core/src/main/java/org/bouncycastle/asn1/x509/CRLNumber.java)、[IssuingDistributionPoint](https://github.com/bcgit/bc-java/blob/r1rv87/core/src/main/java/org/bouncycastle/asn1/x509/IssuingDistributionPoint.java)（MVP 不使用）。
- **OCSP 预留**：[OCSPReq](https://github.com/bcgit/bc-java/blob/r1rv87/pkix/src/main/java/org/bouncycastle/cert/ocsp/OCSPReq.java) `getRequestList()` → `Req.getCertID()`；[CertificateID](https://github.com/bcgit/bc-java/blob/r1rv87/pkix/src/main/java/org/bouncycastle/cert/ocsp/CertificateID.java) `matchesIssuer(issuerCert, digCalcProvider)`（同时兼容 SHA-1 和 SHA-256 的 CertID）、`getSerialNumber()`；[BasicOCSPRespBuilder](https://github.com/bcgit/bc-java/blob/r1rv87/pkix/src/main/java/org/bouncycastle/cert/ocsp/BasicOCSPRespBuilder.java)`(SubjectPublicKeyInfo, DigestCalculator)` 构造的是 byKey ResponderID（满足 RFC 9919 §3.2.2），`addResponse(certID, CertificateStatus.GOOD | new RevokedStatus(date, reason) | new UnknownStatus(), thisUpdate, nextUpdate)`，`build(signer, chain, producedAt)`；[OCSPRespBuilder](https://github.com/bcgit/bc-java/blob/r1rv87/pkix/src/main/java/org/bouncycastle/cert/ocsp/OCSPRespBuilder.java)`.build(SUCCESSFUL, basic)`；[RespID](https://github.com/bcgit/bc-java/blob/r1rv87/pkix/src/main/java/org/bouncycastle/cert/ocsp/RespID.java)。委托 responder 证书需要 `KeyPurposeId.id_kp_OCSPSigning` 和 `OCSPObjectIdentifiers.id_pkix_ocsp_nocheck`（扩展值为 NULL，RFC 6960 §4.2.2.2.1）。不在 `cert_serial` 中的序列号返回 `unknown`（RFC 6960 §2.2）。

### 4.6 算法相关

- RSA、ECDSA 签 CRL/OCSP 没有兼容问题。注意：现在 EC CA 一律用 `SHA256withECDSA`（`CaGenerator` 200/341 行），P-384/P-521 CA 签 CRL 时可以沿用，与证书签名保持一致即可。
- **Ed25519**：RFC 8410 规定签名使用 `id-Ed25519` OID，CA 的 KeyUsage 可以包含 `cRLSign`（§5、§6）。BC 和 Go（`CreateRevocationList` 接受 `crypto.Signer`）都能生成。JDK 15 起内置 EdDSA（[JEP 339](https://openjdk.org/jeps/339)）。但是 Chrome 的证书验证器（BoringSSL `pki/`，[README](https://raw.githubusercontent.com/google/boringssl/main/pki/README.md) 说明 Chrome 使用这份代码）的 `SignatureAlgorithm` 枚举中**没有 Ed25519**（[signature_algorithm.h](https://raw.githubusercontent.com/google/boringssl/main/pki/signature_algorithm.h)），所以 Ed25519 CA 在 Chrome 中连链都建不起来，CRL 签名算法反倒不是瓶颈。Windows CryptoAPI 是否支持 Ed25519 签名的 CRL：未能找到一手来源，待核实。

### 4.7 业务规则

| 主题 | 建议 |
|---|---|
| UI 里的 reason | 默认"未指定"（0，不写扩展），可选 keyCompromise(1)、affiliationChanged(3)、superseded(4)、cessationOfOperation(5)。privilegeWithdrawn(9) 只对 Admin/Superadmin 开放。CA 吊销额外提供 cACompromise(2)。**不提供** certificateHold(6) 和 removeFromCRL(8)（参照 BR §7.2.2 和 RFC 5280 §5.3.1）。keyCompromise 时可以填写 invalidityDate。 |
| 删除与吊销 | 吊销是独立动作，吊销后证书仍可查看和下载。删除**未过期**的证书时，前端提供"同时吊销"选项并默认勾选（reason 默认 cessationOfOperation）。已过期证书的删除不受影响。 |
| 续期 | 现在的续期沿用原公钥（不换密钥），旧证书仍然有效。MVP：续期时把旧序列号写进 `cert_serial`（从而可以吊销），**不自动吊销**旧证书，因为服务可能还没完成替换。可以提供"续期并吊销旧证书（superseded）"选项。换密钥续期另外立项。 |
| 吊销 CA | 在父 CA 的 CRL 中列出**该 CA 的所有历史序列号**（同一公钥的多个续期版本都要列入，否则另一份证书仍能建链）。不级联吊销下级证书（链已失效）。同时设置 `available=0`，禁止继续签发。该 CA 自己的 CRL 继续发布。根 CA 无法被吊销，只能让依赖方移除信任，UI 中要说明。 |
| 权限 | SSL：与 `deleteCert` 相同（所有者、绑定了该 CA 的 Admin、Superadmin）。CA：父 CA 的所有者或 Superadmin。导入的外部 CA 签发的证书不在本平台的 CRL 管辖范围内，不提供吊销。 |
| 审计 | `AuditAction` 新增 `SSL_REVOKE(SSL, SENSITIVE)`、`CA_REVOKE(CA, HIGH)`，detail 记录 serial、reason、invalidityDate。CRL 重签属于系统行为，不进审计日志，只写普通日志。 |
| 监控 | 暴露 `crl.next_update` 指标或健康检查，任意一个 CA 的 CRL 距过期不足 24 小时即告警。 |

### 4.8 分阶段计划

1. **P0 数据层**：新建 `cert_serial` 表并回填；签发、续期、导入时写入。还没有对外功能，但从这一步开始不再丢失序列号。
2. **P1 MVP**：`revocation` 表、吊销 API 和 UI、审计、`crl` 表与生成器、`GET /pki/crl/{uuid}.crl(.pem)`、CDP 扩展（加 `crl-base-url` 配置，未配置时不写 CDP）、`managed()` 更新、删除时同时吊销。文档中给出 nginx/Envoy/OpenSSL/Java 的配置示例。
3. **P2**：CA 吊销流程；定时刷新加监控；"续期并吊销旧证书"。
4. **P3（可选）**：OCSP responder（预生成或按需签名，委托 responder 证书）。只在确有 Apple 设备或 nginx `ssl_ocsp` 的需求时再做。另一个方向是短期证书加自动化签发（ACME），可以减少对吊销的依赖。

## 5. 风险与待决策问题

1. **CDP 的可用性**：Windows/Schannel、开启了策略的 Chrome、OpenSSL `-crl_check` 在取不到 CRL 时可能 hard-fail。CertVault 宕机会导致依赖方连接失败吗？是否需要支持把 CRL 推送到对象存储或 CDN 作为 CDP（CRL 本身有签名，可以放在不受信任的存储上）？
2. **CDP URL 不能随意更改**：URL 会被写进证书，在证书有效期内都不能变。`crl-base-url` 一经启用就要长期保持稳定。是否单独为它配置域名？
3. **http 还是 https**：BR 要求 http。部分内网策略禁止明文 HTTP，是否允许配置为 https（需要接受链验证可能出现循环依赖）？
4. **没有迁移工具**：是否借这次机会引入 Flyway/Liquibase？如果不引入，就坚持只新建表。
5. **"删除即吊销"的默认值**会改变现有用户的语义，需要产品层面确认。
6. **续期不换密钥**：旧证书和新证书公钥相同，如果因为私钥泄露而吊销，必须把同一公钥的所有证书都吊销。是否在 keyCompromise 时自动处理？
7. **已删除的 CA** 是否继续对外提供 CRL 和 CA 证书？目前 `/pki/ca/{uuid}.crt` 对已删除的 CA 返回 404，与"继续发布 CRL"不一致。
8. **Firefox 142+ 和 Apple 平台**对私有根的实际吊销行为没有找到一手来源，建议在真实设备上抓包验证。

## 来源

（访问日期均为 2026-12-17）

- RFC 5280: https://www.rfc-editor.org/rfc/rfc5280.txt
- RFC 6960: https://www.rfc-editor.org/rfc/rfc6960.txt
- RFC 5019（已被取代）: https://www.rfc-editor.org/rfc/rfc5019.txt ；状态: https://www.rfc-editor.org/rfc/rfc5019.json
- RFC 9919: https://www.rfc-editor.org/rfc/rfc9919.txt
- RFC 9654: https://www.rfc-editor.org/rfc/rfc9654.txt
- RFC 7633: https://www.rfc-editor.org/rfc/rfc7633.txt
- RFC 8410: https://www.rfc-editor.org/rfc/rfc8410.txt
- RFC 9608: https://www.rfc-editor.org/rfc/rfc9608.txt
- CA/B Forum Baseline Requirements v2.3.2: https://cabforum.org/working-groups/server/baseline-requirements/requirements/
- Let's Encrypt: https://letsencrypt.org/2024/07/23/replacing-ocsp-with-crls/ ， https://letsencrypt.org/2024/12/05/ending-ocsp/ ， https://letsencrypt.org/2025/08/06/ocsp-service-has-reached-end-of-life/
- Chromium CRLSets: https://www.chromium.org/Home/chromium-security/crlsets/
- Chrome 策略定义: https://raw.githubusercontent.com/chromium/chromium/main/components/policy/resources/templates/policy_definitions/Miscellaneous/RequireOnlineRevocationChecksForLocalAnchors.yaml ， https://raw.githubusercontent.com/chromium/chromium/main/components/policy/resources/templates/policy_definitions/Miscellaneous/EnableOnlineRevocationChecks.yaml
- BoringSSL pki: https://raw.githubusercontent.com/google/boringssl/main/pki/README.md ， https://raw.githubusercontent.com/google/boringssl/main/pki/signature_algorithm.h
- Mozilla: https://hacks.mozilla.org/2025/08/crlite-fast-private-and-comprehensive-certificate-revocation-checking-in-firefox/ ， https://wiki.mozilla.org/CA/Revocation_Checking_in_Firefox ， https://wiki.mozilla.org/CA/History_of_Revocation_Checking ， https://firefox-admin-docs.mozilla.org/reference/policies/preferences ， https://bugzilla.mozilla.org/show_bug.cgi?id=1726496
- Apple: https://support.apple.com/guide/deployment/distribute-certificates-depcdc9a6a3f/web ， https://support.apple.com/guide/deployment/certificate-revocation-payload-settings-depe1368571f/web ， https://developer.apple.com/documentation/security/revocation-policy-constants
- Microsoft: https://learn.microsoft.com/en-us/previous-versions/windows/it-pro/windows-server-2008-R2-and-2008/ee619754(v=ws.10) ， https://learn.microsoft.com/en-us/windows/win32/api/wincrypt/nf-wincrypt-certgetcertificatechain ， https://learn.microsoft.com/en-us/security/trusted-root/program-requirements
- OpenSSL: https://docs.openssl.org/3.5/man1/openssl-verification-options/ ， https://docs.openssl.org/master/man1/openssl-verify/
- Java SE 25: https://docs.oracle.com/en/java/javase/25/docs/api/java.base/java/security/cert/PKIXRevocationChecker.html ， https://docs.oracle.com/en/java/javase/25/security/java-pki-programmers-guide.html ， https://docs.oracle.com/en/java/javase/25/security/java-secure-socket-extension-jsse-reference-guide.html ， https://openjdk.org/jeps/339
- Go: https://raw.githubusercontent.com/golang/go/master/src/crypto/x509/verify.go ， https://raw.githubusercontent.com/golang/go/master/src/crypto/x509/x509.go ， https://pkg.go.dev/crypto/x509
- nginx: https://nginx.org/en/docs/http/ngx_http_ssl_module.html
- curl: https://curl.se/docs/manpage.html
- Envoy: https://www.envoyproxy.io/docs/envoy/latest/api-v3/extensions/transport_sockets/tls/v3/common.proto
- Kubernetes: https://kubernetes.io/docs/reference/access-authn-authz/authentication/
- Spring MVC HTTP Caching: https://docs.spring.io/spring-framework/reference/web/webmvc/mvc-caching.html
- Bouncy Castle（bc-java，tag r1rv87 / main）: https://github.com/bcgit/bc-java/blob/r1rv87/pkix/src/main/java/org/bouncycastle/cert/X509v2CRLBuilder.java ， …/cert/jcajce/JcaX509v2CRLBuilder.java ， …/cert/ocsp/BasicOCSPRespBuilder.java ， …/cert/ocsp/OCSPReq.java ， …/cert/ocsp/CertificateID.java ， …/cert/ocsp/RespID.java ， …/cert/ocsp/OCSPRespBuilder.java ， …/cert/ocsp/RevokedStatus.java ， https://github.com/bcgit/bc-java/blob/r1rv87/core/src/main/java/org/bouncycastle/asn1/x509/CRLReason.java ， …/asn1/x509/CRLNumber.java ， …/asn1/x509/IssuingDistributionPoint.java ， …/asn1/x509/KeyPurposeId.java ， …/asn1/ocsp/OCSPObjectIdentifiers.java ， https://raw.githubusercontent.com/bcgit/bc-java/main/core/src/main/java/org/bouncycastle/asn1/x509/V2TBSCertListGenerator.java
- 仓库代码（只读）：`server/src/main/java/com/gregperlinli/certvault/certificate/{CaGenerator,SslCertGenerator,CertExtensions,PkiExtensions}.java`、`controller/PkiController.java`、`config/WebSecurityConfig.java`、`service/impl/{CertificateServiceImpl,CaServiceImpl}.java`、`audit/AuditAction.java`、`utils/SchedulerLock.java`、`resources/sql/schema-mysql.sql`
