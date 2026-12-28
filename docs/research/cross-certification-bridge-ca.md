# CertVault CA 交叉信任（cross-certification）与 Bridge CA 调研报告

> 调研日期：2026-12-23。CA/B Forum Baseline Requirements（下称 BR）、浏览器和各库的源码、Let's Encrypt 证书链等会随时间变化的内容，均以该日访问的页面为准。源码链接多指向主干分支，行为可能随版本变化。
> 未找到一手来源的说法标为「未能找到一手来源，待核实」。客户端行为区分「文档/源码」和「实测」，实测环境和完整结果见附录。
> 代码行号对应提交 `c1b2e31`（`dev`，后端 3.7.2）。下文 `certificate/`、`service/` 等路径省略前缀 `server/src/main/java/com/gregperlinli/certvault/`，前端路径省略 `frontend/src/`。

## 结论

- **能做，但现在的 CertVault 没有这个功能。** X.509 和 BouncyCastle 都不是障碍，障碍在数据模型：一个 CA 只有一个 `parent_ca` 和一张 `cert`（`domain/entities/Ca.java` 59–72 行），私钥必填，也没有 CSR 入口。交叉信任要求「同一主题和密钥对应多张证书」，需要新增一张 CA 证书表。
- **推荐顺序：先修现存缺陷，再做一期「根轮换与平台内交叉签发」，二期「外部 CA 双向交叉加名称约束」按需做。三期 Bridge CA 暂不建议做**，除非有 4 个以上各自独立运营的 PKI，并且有中立的一方负责治理（理由见 1.4）。
- **必须先修三个现存缺陷**，它们不做交叉也会出错，都已实测（4.3 节）：
  1. `pathLen` 不随层级递减。平台能签出「根 → I1(1) → I2(1) → I3(0) → 终端」，这条链上的终端证书验证失败。
  2. 续期导入的中间 CA 会得到一张坏证书：issuer 仍是原上级，却用自己的私钥签名，名称约束也丢失，并覆盖原证书。
  3. 签发中间 CA 时，issuer 的 DN 经字符串重新编码。上级 DN 若为 PrintableString，Go 会拒绝这条链。
- **名称约束只对经过交叉证书的路径有效。** 依赖方如果同时直接信任了对方的根，约束就不起作用（用例 09）。只允许 DNS 名称的约束也不限制 IP SAN，要同时显式排除全部 IP（用例 07、08）。
- **不能指望客户端自己找到交叉证书。** Chrome 会按 AIA 下载，Firefox、Go 和默认配置的 Java 不会，所以服务端要把交叉证书放进 TLS 链。OpenSSL 和 GnuTLS 遇到违反约束的候选证书时不会换一条路径重试，**证书的发送顺序会影响结果**（用例 16、18、21）。
- **策略映射的互操作性差。** RFC 5280 建议把 `policyMappings` 标为 critical，但实测 Firefox 159 和 GnuTLS 3.8.14 会因此拒绝整条链。OpenSSL 默认根本不检查策略。因此策略映射不能作为主要的安全边界，应优先使用 `pathLen` 和名称约束。
- **不改代码时**，可以直接分发多个信任根，或导出 CA 私钥后用 openssl 离线签交叉证书。后者平台不知情，无法吊销，还要让私钥离开平台，只适合应急。

---

## 1. 概念与取舍

### 1.1 术语

| 概念 | 含义 | 解决的问题 |
|---|---|---|
| 交叉证书 | 签发者和主体是不同 CA 的 CA 证书（[RFC 5280 §3.2](https://www.rfc-editor.org/rfc/rfc5280.txt)）。BR 的说法更具体：与已有 CA 证书使用**相同主题名和公钥**的 CA 证书（[BR §7.1.2.2](https://cabforum.org/working-groups/server/baseline-requirements/requirements/)） | 让只信任 A 的依赖方也能验证 B 签发的证书，不必改动依赖方的信任库 |
| 单向交叉 | A 给 B 签，B 不给 A 签 | A 的用户信任 B，反过来不成立 |
| 双向交叉 | A、B 互相签发。这是两张独立的证书，可以有不同约束（[RFC 5217 §2.2.2、§3.3.2.1](https://www.rfc-editor.org/rfc/rfc5217.txt)） | 双方用户互认 |
| 一个 CA 多张证书 | CA 的本质是「名称 + 密钥」，可以由多张证书表示。Let's Encrypt 的说明是："a CA is most correctly thought of as a key and a name"（[LE Chains of Trust](https://letsencrypt.org/certificates/)） | 同一个 CA 同时挂在多个根下 |
| 根轮换互签 | 旧根私钥签新根公钥（new with old），新根私钥签旧根公钥（old with new）（[RFC 9810 §4.4](https://www.rfc-editor.org/rfc/rfc9810.txt)，两张都是可选的） | 新根还没分发到所有设备时，旧设备仍能验证新证书 |
| Bridge CA | 不给终端实体签发证书、只与各 PKI 交叉认证的 CA。它**不得**作为任何域的信任锚（[RFC 5217 §3.3.2.2](https://www.rfc-editor.org/rfc/rfc5217.txt)） | 多个独立 PKI 互认时减少交叉证书的数量 |

### 1.2 方向容易弄反

「A 给 B 签交叉证书」的效果是**信任 A 的人开始信任 B**，而不是信任 B 的人信任 A。例如校园根 A 希望合作单位的设备信任校内站点，应当由**合作单位的 CA 给 A 签**，A 再把这张证书导入平台并发布。只实现「平台给外部签」解决不了这个需求，所以二期必须同时支持签出和导入。

### 1.3 与直接分发多个信任根相比

| 维度 | 分发多个根 | 交叉签名 | Bridge CA |
|---|---|---|---|
| 依赖方改动 | 每台设备都要安装新根 | 不改信任库，但要能拿到交叉证书 | 同左，路径更长 |
| 约束能力 | 弱。信任锚上的约束是否执行由实现决定（[RFC 5937](https://www.rfc-editor.org/rfc/rfc5937.txt)） | 强。约束写在中间证书里，验证时按 RFC 5280 §6.1 执行 | 强，但要协调各域的策略 |
| 撤回信任 | 逐台删除根 | 吊销一张交叉证书。但很多客户端默认不查吊销，见[吊销调研](certificate-revocation.md) | 吊销桥与该成员之间的证书 |
| 客户端兼容性 | 最好，单一路径 | 取决于路径构建能力 | 最差 |
| 运维和排错 | 简单 | 中等，同一叶子有多条链 | 复杂，另需治理文件和审计 |

对 MDM 或组策略能覆盖的设备，**直接分发新根更简单可靠**。交叉签名适合管不到信任库的设备，以及根轮换的过渡期。

Let's Encrypt 的经历可以参考。它先由 IdenTrust 交叉签名获得信任，2024 年停用这张交叉证书，理由包括握手中的证书字节减少 40% 以上和显著降低运营成本（[LE 2023-07-10](https://letsencrypt.org/2023/07/10/cross-sign-expiration.html)）。目前它的新根 Root YE、Root YR 又分别由 ISRG Root X2、X1 交叉签名，默认链为 `EE ← YR1 ← Root YR ← ISRG Root X1`（[LE Chains of Trust](https://letsencrypt.org/certificates/)，2026-11-11 更新）。这正是本报告一期要做的事：**新根使用新名称，由旧根交叉签名**。

### 1.4 Bridge CA 对校园/企业是否值得

一般不值得。

- **数量上**，n 个 PKI 全部双向互认，直接交叉要 n(n−1) 张证书，经过桥要 2n 张。n=2 时桥更多（4 对 2），n=3 时持平（6 对 6），n≥4 才开始减少（此处为按定义计算）。
- **治理上**，RFC 5217 要求桥对各域中立，使用自己的策略 OID，映射方法公开，并建议由各方认可的独立第三方或联合体运营。美国联邦桥（FBCA）有独立的证书策略（[FBCA CP v3.9](https://www.idmanagement.gov/docs/fpki-x509-cert-policy-fbca.pdf)，2025-12-16）、交叉认证评估流程（[评估框架 v5.1](https://www.idmanagement.gov/docs/fbca-cross-certification-eval-fw.pdf)），成员每年接受审计（[FPKI 101](https://www.idmanagement.gov/university/fpki/)）。
- **技术上**，桥的安全性很大程度上依靠策略映射，而主流 TLS 客户端对它的支持最不一致（第 3 节）。

同一单位内的多个部门应使用**一个根加多个中间 CA**。两三个单位互认，用带名称约束的直接交叉。

## 2. 约束与安全

### 2.1 主要风险：信任会传递

RFC 4158 §1.5.3 指出交叉认证的两个主要问题：信任传递产生预期之外的路径，以及高保证 PKI 与低保证 PKI 互联后保证等级被稀释（[RFC 4158](https://www.rfc-editor.org/rfc/rfc4158.txt)）。没有约束的交叉证书等于**把对方的整个 PKI，以及对方以后再交叉的任何 PKI，都纳入己方信任**。对方任意一个子 CA 被攻破，都能签出己方用户认可的任意域名证书。

### 2.2 可用的约束

| 约束 | 作用 | 要点 |
|---|---|---|
| `basicConstraints.pathLen`（[RFC 5280 §4.2.1.9](https://www.rfc-editor.org/rfc/rfc5280.txt)） | 限制其后**非自签发**中间证书的数量 | 应设为对方到终端证书之间实际的子 CA 层数。它不限制横向：对方在层数以内仍可再交叉。自签发证书（主题与签发者同名）不计数 |
| `nameConstraints`（§4.2.1.10） | 限制后续证书的名称 | MUST critical。某类名称没有列出，就**不限制该类**。约束不检查自签发证书，除非它是最后一张。DNS 约束写 `b.example`，会匹配本身和所有子域 |
| `extendedKeyUsage`（写在 CA 证书上） | 限定用途 | BR 对非关联方的交叉证书要求限制 EKU（[BR §7.1.2.2.3](https://cabforum.org/working-groups/server/baseline-requirements/requirements/)）。CertVault 不受 BR 约束，但只为 TLS 互认时建议只写 `serverAuth`，需要 mTLS 再加 `clientAuth` |
| `policyMappings`（§4.2.1.5） | 声明两个域的策略等价 | SHOULD critical，MAY 支持。不得映射 anyPolicy |
| `policyConstraints`（§4.2.1.11） | `requireExplicitPolicy` 要求整条链有可接受的策略，`inhibitPolicyMapping` 禁止继续映射 | MUST critical。没有 `requireExplicitPolicy` 时，不关心策略的依赖方不会因策略不匹配而拒绝 |
| `inhibitAnyPolicy`（§4.2.1.14） | 禁止用 anyPolicy 匹配 | 与 CertVault 冲突：平台签发的中间 CA 都写 anyPolicy（`certificate/CertExtensions.java` 116–118 行） |
| 有效期 | 控制失控时间 | 交叉证书应明显短于根。Let's Encrypt 的过渡交叉证书为 3 年 |

策略处理算法已由 [RFC 9618](https://www.rfc-editor.org/rfc/rfc9618.txt)（2024-08）更新：原算法的策略树可以指数增长，曾造成拒绝服务漏洞（文中引用 CVE-2023-0464）。平台自己校验时应使用已更新的实现。

FBCA 的交叉证书规格可以作为严格做法的参考（[FBCA 证书规格 v2.0](https://www.idmanagement.gov/docs/fpki-x509-cert-profiles-fbca.pdf) Worksheet 3）：`requireExplicitPolicy=0` 必须存在；`inhibitPolicyMapping` 对普通 CA 为 0，对桥通常为 1；`inhibitAnyPolicy=0`；名称约束可选但必须 critical。**两份来源在这里不一致**：RFC 5217 §3.3.2.2 建议 `requireExplicitPolicy` 大于 0，FBCA 要求等于 0。

### 2.3 名称约束的三个陷阱（实测）

1. **依赖方直接信任对方根时约束失效。** 信任库同时有 A、B 两个根，B 签发的 `www.bank.example` 在 OpenSSL 3.5、Go、Java 中都通过，因为它们走了不经过交叉证书的路径（用例 09）。
2. **只写 `permitted;DNS` 不限制 IP。** SAN 只有 `10.1.2.3` 的证书在五个实现中全部通过，加上 `excluded` 全部 IPv4 和 IPv6 之后全部拒绝（用例 07、08）。邮件、URI 同理。
3. **CN 也可能被当作 DNS 名称检查。** 用例 07 最初的叶子写了 `CN=ip`，被 Java 和 GnuTLS 判为违反 DNS 约束，去掉 CN 后才通过。CertVault 的证书始终带 CN（`certificate/SslCertGenerator.java` 102 行），受约束 CA 下的 CN 也必须落在允许范围内。

`directoryName` 约束也有兼容问题。RFC 5280 要求应用必须支持它，但 Go 文档写明不支持（[verify.go](https://raw.githubusercontent.com/golang/go/master/src/crypto/x509/verify.go)），实测报 `unhandled critical extension`；GnuTLS 对符合约束的证书也拒绝（用例 34）。**TLS 场景只用 DNS 和 IP 约束。**

### 2.4 吊销交叉证书的影响

- 交叉证书列在**签发者**的 CRL 里。A 吊销「A 签 B」，只切断信任 A 的一侧。直接信任 B 的依赖方不受影响。实测：开启 `-crl_check_all` 时，信任 A 的验证报 `certificate revoked`，信任 B 的仍为 OK，不查 CRL 时信任 A 的也仍为 OK（附录 A.5）。
- 因此吊销交叉证书**不等于**吊销 CA，不应停用该 CA。
- B 的私钥泄露时，所有签发者都要各自吊销手里的那张，任何一张漏掉都会留下可用路径。
- 双向交叉要分别吊销。对方签给我们的证书只能由对方吊销，平台能做的是停止发布它。

### 2.5 AKI/SKI

- RFC 5280 §4.2.1.1 要求 AKI 含 `keyIdentifier`。同一密钥的多张证书只要 SKI 相同，都能匹配。
- **AKI 不能用 issuer + serial 形式。** 它把叶子绑定到某一张具体的 CA 证书。RFC 4158 §5.3 明确指出交叉认证会使这种形式匹配失败。实测 OpenSSL 3.5.5 和 1.0.2u 都报找不到签发者，Go、Java、GnuTLS 通过（用例 30）。
- CertVault 只写 `keyIdentifier`，并优先取签发者证书里的 SKI（`certificate/CertExtensions.java` 66–77 行），这一点已经满足要求。
- **交叉证书的 SKI 必须照抄主体 CA 现有证书的值**，不能重新计算。OpenSSL 会比较 AKI 和 SKI，不一致就不认作签发者（[v3_purp.c `X509_check_akid`](https://raw.githubusercontent.com/openssl/openssl/openssl-3.5/crypto/x509/v3_purp.c)）。外部 CA 的 SKI 算法可能与平台不同，而现有 `keyIdentifiers()` 总是重新计算 SKI。

## 3. 客户端兼容性

### 3.1 矩阵

「多路径」指第一条候选路径失败后能否改走另一条。除注明「文档/源码」外，均为实测。

| 客户端 | 多路径 | 自动按 AIA 取证书 | 名称约束 | 策略约束 |
|---|---|---|---|---|
| OpenSSL 3.5.5 | **不回溯**。文档原文为 "no backtracking is performed"，优先用信任库、优先选当前有效的证书（[文档](https://docs.openssl.org/3.5/man1/openssl-verification-options/)）。能跳过过期证书，不能跳过违反约束的证书 | 验证选项文档没有此功能，实测缺证书时失败 | 执行，含 dirName | **默认不检查**，critical 的策略扩展也不会导致拒绝。要加 `-policy_check` / `-policy` |
| OpenSSL 1.0.2u | 不回溯，默认优先用对方发来的证书 | 同上 | 执行 DNS，但不支持排除 IP，报 `unsupported name constraint type` | 默认不检查 |
| Go 1.25.0 | 支持。以主题、公钥、SAN 判断环路，签名检查最多 100 次（[verify.go](https://raw.githubusercontent.com/golang/go/go1.25.0/src/crypto/x509/verify.go)） | 不支持，中间证书由调用方提供（源码） | 执行 DNS/IP/邮件/URI，**不支持 dirName** | 执行（[Go 1.24 起](https://go.dev/doc/go1.24)） |
| Java 25（JDK PKIX） | 支持 | 默认关闭。要设 `enableAIAcaIssuers=true`，**并且**配置 `allowedAIALocations`，它默认拒绝所有地址（[PKI 指南](https://docs.oracle.com/en/java/javase/25/security/java-pki-programmers-guide.html)）。只设前者实测仍失败 | 执行，含 dirName | 执行 |
| GnuTLS 3.8.14 | **不回溯**，过期的交叉证书排在前面也会失败 | 默认不取，应用可自行设置回调（[手册](https://www.gnutls.org/manual/gnutls.html)） | 执行 DNS/IP，dirName 一律失败 | **不支持**，critical 的策略映射或策略约束会导致拒绝 |
| Chrome 159（Linux） | 支持，最多 20 次迭代（[源码](https://chromium.googlesource.com/chromium/src/+/main/net/cert/cert_verify_proc_builtin.cc)） | **支持**，接受 DER、PKCS#7 和 PEM，每张证书最多 5 个 URL（[源码](https://chromium.googlesource.com/chromium/src/+/main/net/cert/internal/cert_issuer_source_aia.cc)） | 执行，含 dirName | 执行 |
| Firefox 159（Linux） | 支持，逐个尝试候选（[pkixbuild.cpp](https://raw.githubusercontent.com/mozilla-firefox/firefox/main/security/nss/lib/mozpkix/lib/pkixbuild.cpp)） | **不支持**。预加载的中间证书只来自 Mozilla 根计划披露的 CA（[Mozilla wiki](https://wiki.mozilla.org/Security/CryptoEngineering/Intermediate_Preloading)），不含私有 PKI | 执行，含 dirName | 不处理策略映射（[pkix.h](https://raw.githubusercontent.com/mozilla-firefox/firefox/main/security/nss/lib/mozpkix/include/pkix/pkix.h)）。critical 的 `policyMappings` 导致拒绝，改为非 critical 后通过 |
| Windows CryptoAPI | 文档：给每条链打分取最优，同分取最短（[Microsoft](https://learn.microsoft.com/en-us/troubleshoot/windows-server/certificates-and-public-key-infrastructure-pki/secured-website-certificate-validation-fails)） | 文档：默认会取，可用 `CERT_CHAIN_DISABLE_AIA` 关闭（[CertGetCertificateChain](https://learn.microsoft.com/en-us/windows/win32/api/wincrypt/nf-wincrypt-certgetcertificatechain)） | 文档：执行，不支持 X.400、EDI Party、Registered ID（[CERT_TRUST_STATUS](https://learn.microsoft.com/en-us/windows/win32/api/wincrypt/ns-wincrypt-cert_trust_status)） | 文档：有策略约束错误码。**未实测** |
| Apple | 源码：给每条路径打分取最优（[SecTrustServer.c](https://raw.githubusercontent.com/apple-oss-distributions/Security/main/trust/trustd/SecTrustServer.c)） | 源码：允许联网时会取，支持 DER、certs-only CMS 和 PEM（[SecCAIssuerRequest.m](https://raw.githubusercontent.com/apple-oss-distributions/Security/main/trust/trustd/SecCAIssuerRequest.m)） | 源码中有实现，但由编译开关 `POLICY_SUBTREES` 控制（[SecPolicyServer.c](https://raw.githubusercontent.com/apple-oss-distributions/Security/main/trust/trustd/SecPolicyServer.c)）。**正式系统是否启用：未能找到一手来源，待核实** | 源码中验证策略树。**未实测** |

### 3.2 已知问题

1. **OpenSSL 1.0.2 与过期根**：对方发来的链通向信任库中已过期的旧根时，1.0.2 会选这条链并报过期，即使新根已受信任。这就是 2021 年 DST Root CA X3 过期造成大面积故障的原因（[OpenSSL 公告](https://openssl-library.org/post/2021-09-13-letsencryptrootcertexpire/)）。用例 25 用 1.0.2u 复现了它，加 `-trusted_first` 后通过；1.1.0 起该选项默认开启。**旧根过期后，应从信任库删除旧根，并停止发送交叉证书。**
2. **自签根排在交叉证书之前**：`叶子, 中间, B 自签根, A 签 B` 这个顺序在 OpenSSL 两个版本中都失败，因为遇到自签证书就停止向上找（用例 16）。服务端不应发送自签根。
3. **信任锚过期与否的处理不同**：用例 26 中，同样只信任一个已过期的根，Java 的 `CertPathBuilder` 拒绝，而 JSSE 使用的 `X509TrustManager` 接受。Android 也有意不检查信任锚的有效期（[LE 2020-12-21](https://letsencrypt.org/2020/12/21/extending-android-compatibility.html)）。
4. **Windows 服务端可能发错链**：IIS 所在机器若同时信任两条路径的根，会选较短的一条发给客户端，只信任另一个根的客户端随之失败（上表的 Microsoft 文档）。解决办法是在服务器上删除或禁用不需要的证书。

### 3.3 服务端应该发送什么

TLS 1.3 规定叶子必须在最前，每张证书 SHOULD 直接证明前一张，信任锚可以省略（[RFC 8446 §4.4.2](https://www.rfc-editor.org/rfc/rfc8446.txt)）。

| 场景 | 建议发送 |
|---|---|
| 根轮换过渡期 | `叶子, 中间, 旧根签新根`。信任新根或旧根的客户端都能验证（用例 22、23）。不带任何自签根 |
| 过渡期结束或旧根临近过期 | `叶子, 中间` |
| 让外部依赖方信任我们 | `叶子, 中间, 对方签我方根` |
| 同一 CA 有多张交叉证书 | 按站点的主要访问者选**一条**线性链，不要全部放进去。必须放多张时，约束宽松且有效的排在前面（用例 18、19、21） |

## 4. CertVault 现状与差距

### 4.1 逐项核实

| 问题 | 现状 | 依据 |
|---|---|---|
| 单一上级、单张证书？ | 是。`ca` 表只有一列 `parent_ca` 和一列 `cert`，三种数据库相同 | `domain/entities/Ca.java` 59–72；`db/migration/mysql/V1__baseline.sql` 12–15；`postgresql/V1__baseline.sql` 10–13；`h2/V1__baseline.sql` 10–13 |
| 证书链如何拼接？ | 沿 `parent_ca` 逐级读取 `cert` 拼成 PEM，只有一条链。**没有环路保护**，`parent_ca` 成环会死循环。描述文件的实现有深度和去重保护 | `service/impl/CaServiceImpl.java` 326–350；`service/impl/CertificateServiceImpl.java` 227–251；对比 `service/MobileConfigService.java` 137–151 |
| `needRootCa=false` | 无条件删除最后一张，不检查是否自签。顶端是导入的中间 CA 时，会删掉必需的中间证书 | `CaServiceImpl.java` 352–355；`CertificateServiceImpl.java` 253–256 |
| 续期换密钥吗？ | 不换，沿用旧公钥和主题 | `certificate/CaGenerator.java` 289–315 |
| 续期覆盖旧证书吗？ | 覆盖。旧 PEM 不保留，只把序列号记入 `cert_serial`。签发者在平台外时连序列号也不记 | `CaServiceImpl.java` 611–622；`service/RevocationService.java` 89–100、135–145 |
| 导入 CA 必须带私钥？ | 必须。后端校验密钥配对，前端强制选择私钥文件，列为 `not null` | `CaServiceImpl.java` 460、478、492；`components/dialog/cert/ImCaDlg.vue` 46–49；`mysql/V1__baseline.sql` 12 |
| 能导入只有证书的外部 CA？ | 不能 | 同上 |
| 导入时识别上级吗？ | 不识别，`parent_ca` 恒为空，`allow_sub_ca` 恒为 true，忽略证书自身的 `pathLen` | `CaServiceImpl.java` 488–502 |
| 能从外部证书或 CSR 签出交叉证书？ | 不能。签发 CA 总是新生成密钥，后端源码中没有 PKCS#10 处理 | `CaGenerator.java` 74–122、167–173；`CaServiceImpl.java` 518–573 |
| 能导入别人签给我们的交叉证书？ | 不能作为已有 CA 的另一张证书导入。带上私钥能导入成**另一个** CA，问题见 4.4 | `CaServiceImpl.java` 488–503 |
| 签发 `nameConstraints` / `policyMappings` / `policyConstraints`？ | 不支持。解析器能显示名称约束；策略约束只显示十六进制；策略映射没有名称 | `CertExtensions.java` 全文；`certificate/CertAnalyzer.java` 89–109、928–943 |
| 签名算法 | 新 CA 的算法被强制与上级相同；续期时按**主体**公钥选择签名算法，而不是按签发者私钥。RSA 与 EC 之间的交叉会选错算法 | `CaGenerator.java` 78–80、340–353 |

### 4.2 AIA、CRL 与吊销

- **AIA**：叶子的 AIA 指向 `/pki/ca/{签发 CA}.crt`，只返回 `ca.cert` 一张 DER（`controller/PkiController.java` 59–75；`certificate/PkiExtensions.java` 22、44）。RFC 5280 §4.2.2.1 允许 URI 指向单张 DER 证书，或包含多张证书的 certs-only CMS，后者用 `application/pkcs7-mime`，后缀 `.p7c`；客户端 MUST 支持前者，SHOULD 支持后者。实测只信任 A 时，AIA 指向 B 自签根的 `.crt` 失败，指向含「B 自签 + A 签 B」的 `.p7c`，Chrome 159 和配置好的 Java 25 都通过。
- **CRL 仍然成立**：CRL 由「CA 名称 + 密钥」签发，AKI 取 CA 的 SKI（`certificate/CrlBuilder.java` 53–55、72–78）。同一 CA 的多张证书共用一份 CRL，实测经交叉证书验证时，B 的 CRL 有效。前提是**一个密钥只对应一条 `ca` 记录**。
- **序列号登记**：`recordSerial` 用 `parent_ca` 推断签发者（`RevocationService.java` 121–129）。交叉证书的签发者不是 `parent_ca`，必须显式传入。唯一约束是「签发者 + 序列号」（`mysql/V4__certificate_revocation.sql` 13 行），表结构可以沿用。
- **吊销 CA**：`revokeCa` 吊销该 CA 的所有版本并停用它（`CaServiceImpl.java` 675–679）。登记交叉证书后，这个行为适合「CA 私钥泄露」，但还需要「只吊销某张交叉证书」的入口。
- **自签判断**：`RevocationService.java` 141 行、`certificate/MobileConfig.java` 70 行、`CertAnalyzer.java` 460 行都以「主题 = 签发者」判断自签根。同名换密钥的互签证书也满足这个条件，会被误判为根。

### 4.3 现存缺陷（与是否做交叉无关）

> 第 1–4 项已在 3.7.3 修复，下文描述的是修复前的行为。修复不会改动已经签发的证书。

以下 1–3、5 直接调用 `server/target` 中编译好的生产类实测，测试类没有写入仓库（附录 A.6）。

1. **`pathLen` 不递减**。`allowSubCa` 为 true 时写 1，为 false 时写 0（`CaGenerator.java` 184–185）；检查只拒绝「子大于父」（144–151 行）。
   - `new BasicConstraints(int)` 会把 cA 设为 TRUE，所以 0 的分支本身正确（[BC 1.87 源码](https://raw.githubusercontent.com/bcgit/bc-java/r1rv87/core/src/main/java/org/bouncycastle/asn1/x509/BasicConstraints.java)）。根 CA 不写 `pathLen`，与注释「允许无限层级」一致。
   - 注释说「1 表示可签发 1 层下级 CA」，但 I1(1) 下面能签出同样为 1 的 I2，I2 又能签 I3(0)。I1 之后有两张中间证书，超过上限。实测 I3 签发的终端证书报 `path length constraint exceeded`。
   - 平台创建的 `pathLen=0` 的 CA 由服务层拦截（`CaServiceImpl.java` 543–545）。**导入的 CA 不受拦截**，因为 `allow_sub_ca` 恒为 true。实测在导入的 `pathLen=0` 的 CA 下签出了子 CA，其终端证书验证失败。
   - 续期路径有同样的检查（`CaGenerator.java` 276–286、323–325）。
   - 对交叉的影响：`pathLen` 会按照错误的层数计算。
2. **续期导入的中间 CA 产生坏证书**。`parent_ca` 为空，续期走「根 CA」分支：issuer 保留原上级（289 行），签名用自己的私钥（353 行），`pathLen` 变成无限制，名称约束丢失。实测新证书用原上级验证签名失败，用自身公钥验证成功。`renewCa` 随后覆盖原证书（`CaServiceImpl.java` 614–620），签发者在平台外时也没有留下旧版本。
3. **issuer DN 被重新编码**。`new X500Name(parentCert.getSubject().toString())`（`CaGenerator.java` 139、289–290）把 PrintableString 变成 UTF8String。实测 OpenSSL 和 Java 接受，**Go 报 `certificate signed by unknown authority`**，因为它逐字节比较 DN。BR §7.1.2.2 和 FBCA 规格 §4 都要求编码一致。只影响导入的、非 UTF8String 编码的上级。SSL 签发直接使用 `caCert.getSubject()`，没有这个问题（`SslCertGenerator.java` 109）。
4. **任何管理员都能绑定任意 CA**（读代码所得，未实测）。`POST /admin/cert/ca/bind/create` 只检查用户存在，不检查操作者是否拥有该 CA（`controller/AdminController.java` 696–704；`service/impl/CaBindingServiceImpl.java` 41–54），而绑定后就能用它签发子 CA（`CaServiceImpl.java` 547–558）。CA 的 UUID 会出现在公开证书的 AIA 中，不算秘密。**交叉签发不能沿用「已绑定即可签发」的规则**，这个问题也建议单独处理。
5. **链分析只走一条路径**。`CertAnalyzer.java` 466–478 行取第一个能验证签名的签发者。实测：
   - 自签根在前时，其余交叉证书显示为「无关」；过期的交叉证书在前时，仍选过期的那张。
   - 同名换密钥的互签证书被判为自签，结果是 `BROKEN`，实际上这条链有效。
   - 违反 `pathLen` 或名称约束的链显示 `COMPLETE`。接口说明只承诺检查签名（`domain/dto/CertChainDTO.java`），但用户容易理解为「验证通过」。

### 4.4 不改代码能做到什么

| 做法 | 可行性 | 代价 |
|---|---|---|
| 直接分发多个根，Apple 设备逐个安装 `/pki/ca/{uuid}.mobileconfig` | 可行，**推荐** | 需要能管理设备 |
| 用旧根导出的私钥，以 openssl 离线签「旧根签新根」，手工放进服务器的链文件 | 可行 | 私钥离开平台；平台没有这张证书的序列号，不能吊销，也不能通过 AIA 分发 |
| 把交叉证书和我方私钥一起导入，成为第二个 CA | 能导入，**不建议** | 同一密钥有两个 UUID，**各自发布内容不同的 CRL**；点「续期」会触发 4.3 的缺陷 2；导出不含根的链会删掉这张交叉证书 |
| 用平台签一个子 CA，把私钥交给对方 | 可行，但这不是交叉 | 我方持有对方的私钥，不符合互认的前提 |

### 4.5 权限、审计、令牌、MCP 和前端

- **权限**：CA 接口限 Admin/Superadmin（`AdminController.java` 41 行）。续期、吊销按所有者或超级管理员判断；签发子 CA 还接受绑定关系。
- **审计**：`CA_*` 动作在 `audit/AuditAction.java` 35–44 行，新增枚举即可。`action` 列宽 40，`detail` 列宽 2000（`mysql/V1__baseline.sql` 189、207），不能把整张证书写进 `detail`。
- **API 令牌**：新路径必须登记到 `security/TokenPermission.java`。没有细分权限的旧令牌，对非 `explicit` 权限一律放行（190–193 行）。**新增的交叉签发权限必须设为 `explicit`**，否则现有 admin 令牌会自动获得它。
- **OAuth**：官方客户端的可用范围是「除 `mcp` 和 `ca:privkey` 外的全部权限」（`oauth/OAuthResources.java` 36–37），新增权限会自动进入，需要显式排除。
- **MCP**：CA 工具只有 `list_cas` 和 `get_ca` 两个只读工具（`mcp/CertVaultTools.java` 256–302），`get_ca` 返回单条链，摘要只有 `parentCa`（614–616 行）。
- **信任星图**：`TrustConstellation.vue` 把 `parentCa === null` 当作根（96 行），每颗星只画一条到上级的线（176–199 行），连线以子节点 ID 为 key，多条边会重复。双向交叉会成环，不能直接套用现在的分层布局。
- **证书链图**：`ChainConstellation.vue` 107–123 行按数组顺序连线，`CertChainView.vue` 只接受一条 `result.chain`。
- **列表**：导入的中间 CA 因 `parentCa` 为空，被标成「根」（`CertMgr.vue` 467–469），详情中上级显示为「自签名」（`DispCertInfoDlg.vue` 56），也不能吊销（`CertMgr.vue` 125–129）。

## 5. 实现方案

### 5.1 总体设计

- `ca` 表继续表示「名称 + 密钥」，UUID、所有者、绑定关系和 CRL 都不变。
- 新表 `ca_certificate` 存这个 CA 的**所有证书**。`ca.cert` 保留，作为主证书的副本，现有接口不变。
- `parent_ca` 继续表示主证书的上级，只用于默认布局和默认链。其他边从 `ca_certificate` 得到。
- 不把交叉证书建成另一条 `ca` 记录，避免同一密钥出现两份 CRL。

以下 DDL 已在 MySQL 8.4.13、PostgreSQL 17.12 和 H2 2.5.252 上接在 `V1__baseline.sql` 之后执行成功。三个迁移当时合并执行，没有经过 Flyway。

### 5.2 第 0 期：修复现存缺陷

1. 子 CA 的 `pathLen` 上限为「父 − 1」。父为 0 时拒绝签发，父无限制时按请求值。导入时按证书的 `pathLen` 设置 `allow_sub_ca`。
2. 续期时，如果证书不是自签且上级不在平台上，拒绝并说明「请向签发者申请续期后重新导入」。自签判断改为「同名且能用自身公钥验证签名」。
3. issuer 和 subject 直接使用 `X500Name` 对象，不经过字符串。
4. 签名算法按签发者私钥选择。
5. 拼链增加环路和深度保护，`needRootCa=false` 只删除自签证书。
6. 绑定 CA 时检查操作者是所有者或超级管理员。这会改变现有行为，需要确认。
7. 提供只读检查，列出已经存在的无效层级。它们不能自动修复，要用更大的 `pathLen` 重签上级。

### 5.3 第一期：根轮换、平台内交叉签发、多链下载

**数据模型（V9）**，MySQL：

```sql
create table if not exists ca_certificate
(
    id           bigint auto_increment primary key,
    uuid         varchar(100) not null,
    subject_kind varchar(10)  not null default 'LOCAL' comment 'LOCAL=ca 表，EXTERNAL=external_ca 表',
    subject_uuid varchar(100) not null comment '主体 CA',
    issuer_kind  varchar(10)  null comment 'LOCAL / EXTERNAL，未知为空',
    issuer_uuid  varchar(100) null comment '签发 CA，未知为空',
    kind         varchar(12)  not null comment 'SELF / SUBORDINATE / CROSS',
    cert         text         not null,
    fingerprint  varchar(64)  not null comment 'DER 的 SHA-256',
    serial_hex   varchar(64)  not null,
    not_before   datetime     not null,
    not_after    datetime     not null,
    is_primary   tinyint(1)   not null default 0 comment '与 ca.cert 相同的那一张',
    published    tinyint(1)   not null default 1 comment '是否进入 p7c 与链下载',
    created_by   int          null,
    created_at   datetime(3)  not null,
    deleted      tinyint(1)   not null default 0,
    constraint ca_certificate_uuid_uk unique (uuid),
    constraint ca_certificate_fp_uk unique (subject_uuid, fingerprint),
    index ca_certificate_issuer_idx (issuer_uuid)
) comment 'CA 的全部证书（自签、上级签发、交叉、续期前版本）';
```

其他数据库的差异：

| | PostgreSQL | H2 |
|---|---|---|
| 主键 | `bigserial primary key` | `bigint auto_increment primary key` |
| `tinyint(1)` | `boolean`，默认值 `false`/`true` | 同左 |
| `datetime` / `datetime(3)` | `timestamp` / `timestamp(3)` | 同左 |
| 索引 | 单独 `create index if not exists` | 同左 |
| 表名 | 不加引号 | 加双引号，与现有 H2 迁移一致 |
| 注释 | `COMMENT ON` | 省略 |

- **回填**：指纹需要解析证书，不适合写在 SQL 里。参照 `RevocationService.java` 151–192 行，启动后用 `SchedulerLock` 执行一次，靠唯一约束保证幂等。
- **滚动升级**：旧副本续期时只写 `ca.cert`。回填任务应定期检查 `ca.cert` 是否已登记，而不是只在首次启动时运行。
- **续期**：在同一事务内插入新行、切换 `is_primary`、更新 `ca.cert`。旧行保留，但 `published=0`。

**API**：

| 方法与路径 | 说明 |
|---|---|
| `GET /api/v1/admin/cert/ca/{uuid}/certificates` | 列出全部证书及签发者、约束、吊销状态 |
| `POST /api/v1/admin/cert/ca/{uuid}/cross` | 以 `{uuid}` 为主体签发。body：`{issuerCaUuid, expiry, pathLen?, password}` |
| `POST /api/v1/admin/cert/ca/{uuid}/certificates/{certUuid}/revoke` | 只吊销这一张，不停用 CA |
| `PATCH /api/v1/admin/cert/ca/{uuid}/certificates/{certUuid}` | 修改 `published` |
| `GET /api/v1/{user,admin}/cert/ca/{uuid}/chains`、`GET /api/v1/user/cert/ssl/{uuid}/chains` | 列出可用链：终点根、长度、最早到期时间、是否有效 |
| 现有 `…/cer?isChain=true` | 增加可选参数 `anchor={根 CA UUID}`，不传时行为不变 |
| `GET /pki/ca/{uuid}.p7c` | certs-only CMS，`application/pkcs7-mime`，只含已发布、未过期、未吊销的证书 |

`.crt` 继续返回单张，因为地址已写入存量证书。新签发的证书在 AIA 中同时写 `.p7c` 和 `.crt`，RFC 5280 允许多个 `caIssuers`；「两个 URL 并存」没有实测，要列入测试。FBCA 规格要求 `.p7c` 不含自签证书，建议照做，自签根仍由 `.crt` 提供。

**签发逻辑**（新增 `CrossCertificateGenerator`，不要给 `CaGenerator` 继续加分支）：

1. 主体名、公钥、SKI 从主体 CA 的主证书**原样复制**。issuer 用签发者证书的 `getSubject()`，AKI 用签发者的 SKI。
2. 拒绝：主体与签发者密钥相同、签发者停用/过期/已吊销、签发者 `pathLen=0`、主体 CA 已吊销、已有等效的有效交叉证书。
3. `notAfter` 不晚于签发者证书。
4. `pathLen` 默认取主体 CA 现有的下级层数，并且不超过「签发者 − 1」。填得太小时列出会失效的下级 CA。
5. CDP 和 AIA 指向签发者，`certificatePolicies` 沿用 anyPolicy。
6. 序列号显式登记到签发者名下。
7. 签发后，用 JDK PKIX 从签发者的根验证「交叉证书 + 主体下的一条现有链」，不通过则回滚。

**路径枚举**（新增 `CaPathFinder`，下载、描述文件和链接口共用）：以证书为边做深度优先搜索，按「主题 + 公钥」去重（RFC 4158 §5.2 建议），限制深度和路径数；每条候选用 JDK PKIX 验证。默认链仍沿 `parent_ca`，避免升级后输出变化。

**根轮换流程**：创建**新名称**的新根 → 旧根给新根签交叉证书 → 新中间 CA 挂在新根下 → 服务器使用 `anchor=旧根` 的链 → 分发新根 → 切换到 `anchor=新根` → 取消发布交叉证书。不提供「同名换密钥」：RFC 5280 §4.2.1.10 提到自签发证书会绕过名称约束，平台也有多处以同名判断自签（4.2 节）。「新根签旧根」只在设备已删除旧根、但旧叶子仍在用时需要，接口支持，向导默认不签。

**前端**：
- CA 详情增加「证书」标签页，列出每张证书，提供下载、吊销和取消发布。
- 「交叉签发」对话框选择签发者，用一句话说明方向，例如「信任**旧根**的设备将信任**新根**」，并列出受影响的下级数量。
- 导出对话框增加「信任锚」选择，每个选项说明适用对象。
- 信任星图保留 `parentCa` 的布局，交叉关系叠加为带箭头的虚线，双向用两条弧线，连线 key 改用证书 UUID，默认可隐藏。
- 链分析返回多条路径，`CertChainDTO` 增加 `alternatives`，旧字段不变。界面用切换器，不在一张图上画出所有路径。

**权限与审计**：
- 签发者一侧要求**所有者或超级管理员**，绑定关系不够；主体一侧也要求所有者或超级管理员。
- 新增权限 `ca:cross`（admin 范围，`explicit=true`），不进入 OAuth 官方客户端范围。读取接口归入 `ca:view` / `ca:read`。
- 要求输入密码确认，与导出私钥一致。
- 新增审计动作 `CA_CROSS_SIGN`（HIGH）、`CA_CERT_REVOKE`（HIGH）、`CA_CERT_PUBLISH`（SENSITIVE），记录双方 UUID、指纹、序列号、`pathLen` 和到期时间。
- MCP 只扩展读取：`get_ca` 返回证书列表并支持 `anchor`。**不提供签发工具。**

**测试**：
- 单元测试：主题逐字节相同、SKI 相同、RSA 与 EC 互签、`pathLen` 边界、PrintableString 上级、环路。
- 接口测试（参照 `RevocationFlowTest`）：签发、下载两条链、只吊销交叉证书后 CA 仍可用、签发者 CRL 含该序列号、绑定用户被拒绝、无 `ca:cross` 的令牌被拒绝。
- 三种数据库的迁移与回填，两个副本并发续期。
- 互操作：把附录 A.2 的用例做成 CI 脚本，在容器中运行 OpenSSL、Go、Java、GnuTLS。

### 5.4 第二期：外部 CA、双向交叉、名称约束

**数据模型（V10）**，MySQL，其他数据库按上表转换：

```sql
create table if not exists external_ca
(
    id          bigint auto_increment primary key,
    uuid        varchar(100)  not null,
    subject_dn  varchar(1000) not null,
    spki_sha256 varchar(64)   not null,
    comment     varchar(500)  not null,
    owner       int           not null,
    verified_by varchar(500)  null comment '指纹的带外核对记录',
    created_at  datetime(3)   not null,
    deleted     tinyint(1)    not null default 0,
    constraint external_ca_uuid_uk unique (uuid),
    index external_ca_spki_idx (spki_sha256)
) comment '只有公钥证书的外部 CA';
```

单独建表，而不是把 `ca.privkey` 改为可空。现有的签发、绑定、导出、CRL 代码都假设 `ca` 记录有私钥，混在一起要逐处加判断。

**API**：

| 方法与路径 | 说明 |
|---|---|
| `POST /api/v1/admin/cert/external-ca` | 导入外部 CA 证书或 PKCS#10 CSR，不接受私钥 |
| `POST /api/v1/admin/cert/external-ca/{uuid}/cross` | 我方给对方签，必须填写约束 |
| `GET /api/v1/admin/cert/ca/{uuid}/csr` | 用我方 CA 私钥生成 CSR，交给对方签 |
| `POST /api/v1/admin/cert/ca/{uuid}/certificates/import` | 导入对方签给我们的交叉证书 |

**校验**：
- 导入自签证书时验证自签名，由此证明对方持有私钥。非自签证书没有这个证明，要求提供 CSR。两种情况都显示 SHA-256 指纹，要求填写带外核对记录。
- 从 CSR 只取主题和公钥，**不采用其中的扩展**，约束由我方决定。CSR 的主题必须与对方现有 CA 证书逐字节相同，否则对方已签发的证书无法接上。SKI 取自对方现有证书。
- 导入对方签给我们的证书时，公钥、主题、SKI 必须与我方 CA 一致，并且是 CA 证书。能找到签发者时验证签名。

**约束**：
- 外部交叉必须填写 `pathLen` 和 DNS 或 IP 允许列表。不加约束只允许超级管理员操作，并单独确认。
- 只填 DNS 时自动排除全部 IPv4、IPv6；只填 IP 时提示 DNS 不受限制。`nameConstraints` 固定为 critical。
- 不提供 `directoryName` 约束。
- 我方 CA 自身受名称约束时，签发 SSL 前先检查 CN 和 SAN，避免签出无法使用的证书。
- 签发前给出预演：输入域名，显示允许或拒绝。

**吊销**：我方签出的证书走现有 CRL。对方签给我们的显示为「由外部吊销」，只能取消发布。平台不抓取对方的 CRL，避免由外部 URL 引入 SSRF 风险。

**审计**：新增 `EXTERNAL_CA_IMPORT`、`CA_CROSS_IMPORT`、`CA_CSR_EXPORT`（均为 HIGH）。

**测试**：用例 05–09、18–19；两个独立的 CertVault 实例互签；CSR 签名错误、主题编码不同、公钥不匹配等异常输入。

### 5.5 第三期：Bridge CA 与策略映射（暂不建议）

只有 1.4 节的条件成立时才做。

**数据模型（V11）**，MySQL：

```sql
create table if not exists pki_policy
(
    id         bigint auto_increment primary key,
    oid        varchar(200) not null,
    name       varchar(200) not null,
    domain     varchar(200) not null,
    created_at datetime(3)  not null,
    constraint pki_policy_oid_uk unique (oid)
) comment '策略 OID 登记';
alter table ca add column bridge tinyint(1) not null default 0 comment '桥 CA，禁止签发终端证书';
```

- **桥的规则**：禁止签发 SSL 和普通子 CA，禁止绑定用户，不提供 `.mobileconfig`，不进入「可分发的根」列表，只有超级管理员能操作。每个成员签一对证书，桥签给成员的必须带名称约束。
- **`pathLen`**：信任锚签给桥的证书要多算一层。成员有一级中间 CA 时，这张证书的 `pathLen` 至少为 2（用例 11、12）。
- **策略改造**：现在全平台只有一组终端策略 OID，默认是 CA/B Forum 的 OV（`config/properties/PkiProperties.java`），需要改成按 CA 配置，并使用本单位申请的 OID。中间 CA 写 anyPolicy 与 `inhibitAnyPolicy=0` 冲突，也要改为写明具体 OID。
- **API**：创建 CA 时增加 `bridge`；交叉签发增加 `policyMappings`、`requireExplicitPolicy`、`inhibitPolicyMapping`；策略 OID 的增删查。
- **critical 的选择**：没有同时满足规范和所有客户端的方案。

| 编码方式 | OpenSSL 默认 | Go | Java | GnuTLS | Chrome | Firefox |
|---|---|---|---|---|---|---|
| 映射和约束都为 critical（符合 RFC） | 通过，不检查策略 | 执行 | 执行 | **拒绝** | 执行 | **拒绝** |
| 映射非 critical，约束 critical（RFC 允许） | 通过，不检查策略 | 通过 | 通过 | **拒绝** | 通过 | 通过，不检查策略 |
| 都非 critical（约束违反 RFC 的 MUST） | 通过，不检查策略 | 执行 | 执行 | 通过，不检查策略 | 执行 | 通过，不检查策略 |

如果必须做，选第二种，并把真正的安全边界放在名称约束上。

- **前端**：桥用单独的图形，成员围绕桥布局；策略映射用表格编辑。
- **审计**：新增 `BRIDGE_MEMBER_ADD`、`BRIDGE_MEMBER_REMOVE`、`POLICY_CHANGE`（HIGH）。
- **测试**：用例 10–15、31–33；移除一个成员后，其余成员之间不受影响。

### 5.6 不建议做的部分

| 内容 | 理由 |
|---|---|
| 同名换密钥的根轮换 | 自签发证书绕过名称约束，平台多处按同名判断自签。换名称更简单，Let's Encrypt 也这样做 |
| 与公网 CA 交叉签名 | BR 要求被交叉的 CA 本身受 BR 约束并合规（[BR §7.1.2.2](https://cabforum.org/working-groups/server/baseline-requirements/requirements/)），私有 CA 不满足 |
| 无约束的外部交叉 | 等于把对方整个 PKI 纳入信任 |
| 通过 MCP 或 OAuth 应用签发交叉证书 | 影响范围是所有信任签发者的设备，应由人在界面中确认 |
| 链下载时一次给出所有交叉证书 | OpenSSL 和 GnuTLS 的结果取决于顺序 |
| 自动抓取对方的 CRL、AIA | 引入 SSRF 和可用性依赖，收益小 |
| SIA（`caRepository`） | FBCA 要求，但 Java 文档写明不支持，Chrome、Firefox 的路径构建源码中也没有用到 |
| Ed25519 CA 参与交叉 | 平台已确认 Apple 不支持（`certificate/MobileConfig.java` 37–45），Chrome 的情况见[吊销调研 4.6 节](certificate-revocation.md) |

## 6. 需要决策的问题

1. **实际需求是哪一种？** 根轮换（第一期）、让外部单位信任我们、我们信任外部单位（第二期），还是多单位互认（第三期）？
2. 能否用 MDM、组策略直接分发新根？如果覆盖率足够，第一期的交叉签发可以不做，只做第 0 期。
3. 第 0 期是否单独先发版？收紧「绑定 CA」的权限会改变管理员现有的操作方式。
4. 生产数据中是否已经有超过 `pathLen` 的层级，或续期过的导入 CA？本次没有访问生产环境，需要自行检查。
5. 交叉签发是否需要双人复核？平台目前没有审批流程，本方案只要求所有者身份加密码确认。
6. 是否允许超级管理员签发无约束的外部交叉证书？
7. 是否有必须兼容的旧客户端，例如 OpenSSL 1.0.2、旧版 Android，或使用 GnuTLS 的软件？
8. 新证书的 AIA 是否同时写 `.p7c` 和 `.crt`？写入后，在证书有效期内都要保持地址可用。
9. 是否有本单位的 OID 前缀？没有就不能做第三期的策略映射。

## 7. 未核实的内容

- Windows 和 Apple 只看了文档和源码，**没有实测**。Android 没有测试，只引用了 Let's Encrypt 的说明。
- Apple 正式系统是否启用名称约束：未能找到一手来源，待核实。
- 各发行版可能修改过 OpenSSL、GnuTLS 的默认行为，本报告只代表附录列出的版本。
- 4.3 的缺陷 4 和 `needRootCa` 的问题来自读代码，没有通过接口复现。
- Helm 模板和网关没有检查。上线 `/pki/*.p7c` 前，要确认反向代理转发该路径并保留 Content-Type。
- `.p7c` 和 `.crt` 同时写入 AIA 时各客户端的行为没有测试。

---

## 附录：实测记录（2026-12-23）

### A.1 环境与方法

| 实现 | 版本 | 运行方式 |
|---|---|---|
| OpenSSL | 3.5.5（2026-01-27） | 本机 |
| OpenSSL（旧版） | 1.0.2u（2019-12-20） | `alpine:3.8` 容器 |
| Go | 1.25.0 | `golang:1.25.0`，`x509.Verify`，EKU 设为 Any |
| Java | OpenJDK 25.0.5.1 | 本机，分别测 `CertPathBuilder("PKIX")` 与 `X509TrustManager`，不查吊销 |
| GnuTLS | 3.8.14 | `alpine:latest`（3.24.4），`certtool --verify` |
| Chrome / Firefox | 159.0.8154.6 / 159.0 | `mcr.microsoft.com/playwright:v1.65.1-noble`，根 A 导入 NSS 库，`openssl s_server` 提供链 |

所有 CA 使用 EC P-384。固定有效期为 2026-01-01 至 2036-01-01，「过期」证书为 2025-01-01 至 2026-02-01。交叉证书与自签证书使用同一个密钥和主题：

```bash
openssl ecparam -name secp384r1 -genkey -noout -out rootB.key
openssl req -new -key rootB.key -subj "/O=Partner B/CN=Root B" -out xAB.csr
cat > xABnc.ext <<'EOF'
[e]
subjectKeyIdentifier=hash
authorityKeyIdentifier=keyid
basicConstraints=critical,CA:TRUE,pathlen:1
keyUsage=critical,keyCertSign,cRLSign
nameConstraints=critical,permitted;DNS:b.example
EOF
# 由 A 签发，主题和公钥仍是 B
openssl x509 -req -in xAB.csr -CA rootA.pem -CAkey rootA.key \
  -not_before 20260101000000Z -not_after 20360101000000Z \
  -extfile xABnc.ext -extensions e -out xABnc.pem
cat intB.pem xABnc.pem > untrusted.pem
openssl verify -CAfile rootA.pem -untrusted untrusted.pem leafB.pem
# 策略：-policy_check -policy <OID>；吊销：-crl_check_all -CRLfile crls.pem
# p7c：openssl crl2pkcs7 -nocrl -certfile rootB.pem -certfile xAB.pem -outform der -out rootB.p7c
```

### A.2 命令行与库

记号：`xAB` = A 签 B；`Br` = 桥；`nc` = 只允许 `DNS:b.example`；`p0/p1/p2` = pathLen。`intB` 的 pathLen 为 0。✓ 通过，✗ 拒绝。「中间证书」一列按提供的顺序书写。

| # | 场景 | 信任根 | 中间证书 | OpenSSL 3.5.5 | 1.0.2u | Go | Java | GnuTLS |
|---|---|---|---|---|---|---|---|---|
| 01 | 直接交叉 | A | intB, xAB | ✓ | ✓ | ✓ | ✓ | ✓ |
| 02 | 缺交叉证书 | A | intB | ✗ | ✗ | ✗ | ✗ | ✗ |
| 03 | pathLen 超限 | A | intB, xAB(p0) | ✗ | ✗ | ✗ | ✗ | ✗ |
| 04 | pathLen 足够 | A | intB, xAB(p1) | ✓ | ✓ | ✓ | ✓ | ✓ |
| 05 | 名称约束内 | A | intB, xAB(nc) | ✓ | ✓ | ✓ | ✓ | ✓ |
| 06 | 名称约束外（`www.bank.example`） | A | intB, xAB(nc) | ✗ | ✗ | ✗ | ✗ | ✗ |
| 07 | 只约束 DNS，叶子为 IP SAN | A | intB, xAB(nc) | ✓ | ✓ | ✓ | ✓ | ✓ |
| 08 | 另外排除全部 IP | A | intB, xAB(nc+IP) | ✗ | ✗ ① | ✗ | ✗ | ✗ |
| 09 | 约束外，但同时信任 B | A, B | intB, xAB(nc) | ✓ | ✗ ② | ✓ | ✓ | ✗ |
| 10 | 桥 | A | intB, Br→B, A→Br | ✓ | ✓ | ✓ | ✓ | ✓ |
| 11 | 桥，pathLen 1 | A | intB, Br→B, A→Br(p1) | ✗ | ✗ | ✗ | ✗ | ✗ |
| 12 | 桥，pathLen 2 | A | intB, Br→B, A→Br(p2) | ✓ | ✓ | ✓ | ✓ | ✓ |
| 13 | 桥，名称约束外 | A | intB, Br→B(nc), A→Br | ✗ | ✗ | ✗ | ✗ | ✗ |
| 14 | 策略映射匹配（critical） | A | 带策略的桥链 | ✓ ③ | ✓ ③ | ✓ | ✓ | ✗ ④ |
| 15 | 策略不匹配（critical） | A | 同上 | ✓ ③ | ✓ ③ | ✗ | ✗ | ✗ ④ |
| 16 | 自签根在交叉证书前 | A | intB, B 自签, xAB | ✗ | ✗ | ✓ | ✓ | ✓ |
| 17 | 自签根在交叉证书后 | A | intB, xAB, B 自签 | ✓ | ✓ | ✓ | ✓ | ✓ |
| 18 | 约束外，不可用的交叉证书在前 | A | intB, xAB(nc), xAB | ✗ | ✗ | ✓ | ✓ | ✗ |
| 19 | 同上，可用的在前 | A | intB, xAB, xAB(nc) | ✓ | ✓ | ✓ | ✓ | ✓ |
| 20 | 只有过期交叉证书 | A | intB, xAB(过期) | ✗ | ✗ | ✗ | ✗ | ✗ |
| 21 | 过期的在前，有效的在后 | A | intB, xAB(过期), xAB | ✓ | ✗ | ✓ | ✓ | ✗ |
| 22 | 轮换：只信任旧根 | A | 旧根签新根 | ✓ | ✓ | ✓ | ✓ | ✓ |
| 23 | 轮换：只信任新根 | A2 | 旧根签新根 | ✓ | ✓ | ✓ | ✓ | ✓ |
| 24 | 只信任新根，交叉证书已过期 | A2 | 旧根签新根(过期) | ✓ | ✓ | ✓ | ✓ | ✓ |
| 25 | 旧根过期，新旧都信任 | A(过期), A2 | 旧根签新根 | ✓ | ✗ ② | ✓ | ✓ | ✓ |
| 26 | 旧根过期，只信任旧根 | A(过期) | 旧根签新根 | ✗ | ✗ | ✗ | Builder ✗，TrustManager ✓ | ✗ |
| 27 | 同名换密钥 | A | 旧 A 签新 A | ✓ | ✓ | ✓ | ✓ | ✓ |
| 28 | 双向交叉成环 | A | intB, xBA, xAB, B 自签 | ✓ | ✓ | ✓ | ✓ | ✓ |
| 29 | AKI 用 keyid | A | xAB | ✓ | ✓ | ✓ | ✓ | ✓ |
| 30 | AKI 用 issuer+serial | A | xAB | ✗ | ✗ | ✓ | ✓ | ✓ |
| 31 | 仅策略映射改为非 critical，匹配 | A | 带策略的桥链 | ✓ ③ | — | ✓ | ✓ | ✗ ④ |
| 32 | 策略扩展都非 critical，匹配 | A | 同上 | ✓ ③ | — | ✓ | ✓ | ✓ |
| 33 | 同上，不匹配 | A | 同上 | ✓ ③ | — | ✗ | ✗ | ✓ |
| 34 | dirName 约束内 | A | intB, xAB(dirName) | ✓ | — | ✗ ⑤ | ✓ | ✗ |
| 35 | dirName 约束外 | A | intB, xAB(dirName) | ✗ | — | ✗ ⑤ | ✗ | ✗ |

① 报 `unsupported name constraint type`，不是正常的排除判断。② 加 `-trusted_first` 后通过。③ 默认不检查策略。④ 报 `unknown critical extension`。⑤ 报 `unhandled critical extension`。「—」为未测。

### A.3 与文档或预期不一致的地方

- **OpenSSL 3.5.5 的 `-policy_check`**：链中有 `requireExplicitPolicy=0` 时，只加 `-policy_check`，正确映射的链也失败（`no explicit policy`，输出中 Authority Policies 有值而 User Policies 为空）。再加 `-policy 2.5.29.32.0`，或 `-policy` 指定 A 域的 OID 后通过；指定 B 域的 OID 失败。RFC 5280 §6.1.1(c) 中，不关心策略的用户以 any-policy 作为初始集合，OpenSSL 需要显式指定。
- **Java AIA**：只设 `enableAIAcaIssuers=true` 时没有发出请求，必须同时配置 `allowedAIALocations`。

### A.4 浏览器

| 场景 | Chrome 159 | Firefox 159 |
|---|---|---|
| 直接交叉；名称约束内；桥；自签根在前；不可用的交叉证书在前；过期的在前 | 全部 ✓ | 全部 ✓ |
| 缺交叉证书，无 AIA | ✗ `ERR_CERT_AUTHORITY_INVALID` | ✗ `SEC_ERROR_UNKNOWN_ISSUER` |
| 缺交叉证书，AIA 指向 `.crt`（B 自签） | ✗，请求了 1 次 | 未测 |
| 缺交叉证书，AIA 指向 `.p7c`（含 xAB） | **✓**，请求了 1 次 | **✗，没有请求** |
| 名称约束外；pathLen 超限 | ✗ `ERR_CERT_INVALID` | ✗ |
| 策略映射 critical，匹配 | ✓ | **✗** |
| 策略映射 critical，不匹配 | ✗ | ✗ |
| 仅映射非 critical，匹配 | ✓ | ✓ |
| 策略扩展都非 critical，不匹配 | ✗ | ✓（不检查策略） |
| dirName 约束内 / 约束外 | ✓ / ✗ | ✓ / ✗ |

### A.5 吊销与 Java AIA

| 操作 | 结果 |
|---|---|
| `-crl_check_all`，信任 A，xAB 未吊销 | ✓，B 的 CRL 经交叉证书验证有效 |
| A 吊销 xAB，信任 A | ✗ `error 23 … certificate revoked` |
| A 吊销 xAB，信任 B | ✓ |
| A 吊销 xAB，信任 A，不查 CRL | ✓ |
| Java，默认配置，AIA 为 `.crt` / `.p7c` | ✗ / ✗ |
| Java，`enableAIAcaIssuers=true` | ✗ / ✗，没有请求 |
| Java，再加 `allowedAIALocations=http://127.0.0.1:18080/` | ✗ / ✓ |

### A.6 CertVault 生成器与分析器

使用本地 `certvault-server-3.7.0.jar` 中的类。`certificate/` 目录和 `CertUtils.java` 的最后一次提交（`361036a`，2026-12-18）早于该 jar 的构建时间（2026-12-23），与当前源码一致。

| 测试 | 结果 |
|---|---|
| 根 → I1 → I2 → I3，前两级 `allowSubCa=true` | pathLen 依次为 无、1、1、0 |
| I3 签发的终端证书，OpenSSL 验证 | ✗ `path length constraint exceeded` |
| I2 签发的终端证书 | ✓ |
| 在导入的 `pathLen=0` 的 CA 下签子 CA | 签发成功，其终端证书 ✗ `path length constraint exceeded` |
| 续期导入的 A 签 B（含名称约束） | issuer 仍为 Root A，名称约束丢失，pathLen 变为无限制；A 的公钥验证签名失败，自身公钥验证成功 |
| 续期导入的 intB | 同样是自己签名，issuer 仍为 Root B |
| 上级 DN 为 PrintableString | issuer 变为 UTF8String；OpenSSL ✓，Java ✓，Go ✗ |
| 分析「叶子, 旧 A 签新 A（同名）, 旧 A」 | `BROKEN`，实际有效 |
| 分析「叶子, intB, B 自签, xAB, A」 | `COMPLETE`，xAB 和 A 显示为无关 |
| 分析「叶子, intB, xAB(过期), xAB, A」 | `COMPLETE`，选中过期的一张 |
| 分析违反名称约束、违反 pathLen 的链 | 都是 `COMPLETE` |

## 来源

（访问日期均为 2026-12-23）

- RFC：[5280](https://www.rfc-editor.org/rfc/rfc5280.txt)、[4158](https://www.rfc-editor.org/rfc/rfc4158.txt)、[5217](https://www.rfc-editor.org/rfc/rfc5217.txt)、[5937](https://www.rfc-editor.org/rfc/rfc5937.txt)、[8446](https://www.rfc-editor.org/rfc/rfc8446.txt)、[9618](https://www.rfc-editor.org/rfc/rfc9618.txt)、[9810](https://www.rfc-editor.org/rfc/rfc9810.txt)。RFC 5280 的更新列表见 [rfc5280.json](https://www.rfc-editor.org/rfc/rfc5280.json)。其中 2026 年的 [RFC 10007](https://www.rfc-editor.org/rfc/rfc10007.txt) 要求验证 CRL 时检查签发者的 `cRLSign`，平台签发的 CA 证书已带这一位（`CaGenerator.java` 179–180）
- CA/B Forum BR v2.3.2（2026-12-03）：https://cabforum.org/working-groups/server/baseline-requirements/requirements/
- 美国 Federal PKI：[FPKI 101](https://www.idmanagement.gov/university/fpki/)、[FBCA CP v3.9](https://www.idmanagement.gov/docs/fpki-x509-cert-policy-fbca.pdf)、[证书规格 v2.0](https://www.idmanagement.gov/docs/fpki-x509-cert-profiles-fbca.pdf)、[交叉认证评估框架 v5.1](https://www.idmanagement.gov/docs/fbca-cross-certification-eval-fw.pdf)
- Let's Encrypt：[Chains of Trust](https://letsencrypt.org/certificates/)、[2020-12-21](https://letsencrypt.org/2020/12/21/extending-android-compatibility.html)、[2023-07-10](https://letsencrypt.org/2023/07/10/cross-sign-expiration.html)
- OpenSSL：[验证选项 3.5](https://docs.openssl.org/3.5/man1/openssl-verification-options/)、[1.0.2 与过期根](https://openssl-library.org/post/2021-09-13-letsencryptrootcertexpire/)、[x509_vfy.c](https://raw.githubusercontent.com/openssl/openssl/openssl-3.5/crypto/x509/x509_vfy.c)、[v3_purp.c](https://raw.githubusercontent.com/openssl/openssl/openssl-3.5/crypto/x509/v3_purp.c)
- Go：[verify.go（1.25.0）](https://raw.githubusercontent.com/golang/go/go1.25.0/src/crypto/x509/verify.go)、[Go 1.24 发布说明](https://go.dev/doc/go1.24)
- Java：[PKI Programmer's Guide 25](https://docs.oracle.com/en/java/javase/25/security/java-pki-programmers-guide.html)
- Chromium / BoringSSL：[cert_verify_proc_builtin.cc](https://chromium.googlesource.com/chromium/src/+/main/net/cert/cert_verify_proc_builtin.cc)、[cert_issuer_source_aia.cc](https://chromium.googlesource.com/chromium/src/+/main/net/cert/internal/cert_issuer_source_aia.cc)、[path_builder.cc](https://raw.githubusercontent.com/google/boringssl/main/pki/path_builder.cc)
- Mozilla：[pkixbuild.cpp](https://raw.githubusercontent.com/mozilla-firefox/firefox/main/security/nss/lib/mozpkix/lib/pkixbuild.cpp)、[pkix.h](https://raw.githubusercontent.com/mozilla-firefox/firefox/main/security/nss/lib/mozpkix/include/pkix/pkix.h)、[NSSCertDBTrustDomain.cpp](https://raw.githubusercontent.com/mozilla-firefox/firefox/main/security/certverifier/NSSCertDBTrustDomain.cpp)、[Intermediate Preloading](https://wiki.mozilla.org/Security/CryptoEngineering/Intermediate_Preloading)
- Microsoft：[CertGetCertificateChain](https://learn.microsoft.com/en-us/windows/win32/api/wincrypt/nf-wincrypt-certgetcertificatechain)、[CERT_TRUST_STATUS](https://learn.microsoft.com/en-us/windows/win32/api/wincrypt/ns-wincrypt-cert_trust_status)、[多条信任路径](https://learn.microsoft.com/en-us/troubleshoot/windows-server/certificates-and-public-key-infrastructure-pki/secured-website-certificate-validation-fails)
- Apple（开源代码）：[SecTrustServer.c](https://raw.githubusercontent.com/apple-oss-distributions/Security/main/trust/trustd/SecTrustServer.c)、[SecPolicyServer.c](https://raw.githubusercontent.com/apple-oss-distributions/Security/main/trust/trustd/SecPolicyServer.c)、[SecCAIssuerRequest.m](https://raw.githubusercontent.com/apple-oss-distributions/Security/main/trust/trustd/SecCAIssuerRequest.m)
- GnuTLS：[手册](https://www.gnutls.org/manual/gnutls.html)、[verify-high.c](https://gitlab.com/gnutls/gnutls/-/raw/master/lib/x509/verify-high.c)
- Bouncy Castle（tag `r1rv87`）：[BasicConstraints.java](https://raw.githubusercontent.com/bcgit/bc-java/r1rv87/core/src/main/java/org/bouncycastle/asn1/x509/BasicConstraints.java)
- 仓库代码（只读）：第 4 节逐条列出
