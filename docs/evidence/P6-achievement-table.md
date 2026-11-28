# P6 · 报告 8.5 达成度对照表（55 行逐条回填）

> 用法：P7 写报告 §8.5 时**整表粘贴**，与 `01-报告大纲.md` 表 2-4 的行号一一对应（34 R + 8 NFR + 13 S，无漏行）。
> 口径与统计见 [`P6-metrics.md`](P6-metrics.md) §二；证据等级 E1–E5 的定义见该文件 §2.2。
> 判定只有三种：**达成**（判据全部子项有证据）/ **部分达成**（有证据但有缺口）/ **未达成**（无证据或判据不成立）。

## 一、功能需求 R-01…R-34（34 行）

| 编号 | 需求 | 判定 | 证据（等级：用例 / 文件） | 说明（缺口 / 原因） |
|---|---|---|---|---|
| R-01 | 注册账号 | 达成 | E1 `AuthAcceptanceTest#registerRejectsInvalidInput`、`#registerThenLoginAndSeeOwnFiles` | 5 组非法输入均 400；“账户数 +0”靠 `users.username` 唯一约束兜底，用例未逐组计数 |
| R-02 | 登录认证 | 达成 | E1 `AuthAcceptanceTest#loginFailureIsIndistinguishableFromMissingAccount`、TC-R02b `UsernameTruncationUnitTest`、TC-R02c `SessionRegistryRaceUnitTest` | 错误口令与不存在账户同为 401、响应体逐字节相同（同一冻结消息） |
| R-03 | 口令哈希存储 | 达成 | E3 `raw/S-01-password-hashes.txt`；E4 `PasswordEncoder` 用 BCrypt(cost 10) | 库中值形如 `$2a$10$…`；按原口令检索 0 命中 |
| R-04 | 登录失败限速 | 部分达成 | E1 `AuthAcceptanceTest#sixthFailedLoginIsLocked`、`AuditAuthFailClosedTest#wrongPasswordAndLockedAccountKeepTheirStatusWhenAuditWriterThrows` | 5 次失败→第 6 次 429 已验；“5 分 01 秒后恢复”未实测（需真等 5 分钟，改时钟要动产品代码） |
| R-05 | 退出登录 | 达成 | E1 `AuthAcceptanceTest#logoutInvalidatesSession`；E3 `raw/S-09-session.txt`（预置会话 Cookie 仍 401） | 重放旧 Cookie 全部 401，受保护内容 0 次 |
| R-06 | 修改口令 | 达成 | E1 `AuthAcceptanceTest#passwordChangeInvalidatesAllOldSessions`、TC-R06b `AuthEpochAcceptanceTest#oldPasswordLoginCannotSurvivePasswordChange` | 旧会话被批量失效；新口令可登录、旧口令失败 |
| R-07 | 管理员启停账户 | 达成 | E1 `AdminUserStatusAcceptanceTest#adminDisablesUserKillsOldSessionAndAuditsThenEnableAllowsLogin`、`UserStatusAcceptanceTest#disabledAccountIsRejectedOnNextRequestAndSessionIsCleared`、`unit/AdminUserServiceLockoutUnitTest` | 禁用后下一次请求即被拒 + 审计；最后一名管理员不可自锁 |
| R-08 | 未认证访问拦截 | 达成 | E1 `CleanupBNegotiationAcceptanceTest#b05UnauthenticatedMatrix`、`PageAcceptanceTest#unauthenticatedFilesPageRedirectsToLogin`、`UploadHintAndErrorNegotiationAcceptanceTest#anonymousProgrammaticApiRequestStaysJson401` | 页面 302、接口 401 的矩阵化断言 |
| R-09 | 上传大小限制 | 达成 | E1 `FileAcceptanceTest#uploadRejectsOversize`、`CleanupCRealHttpAcceptanceTest#b02RealFormShapeTenMegabyteBoundary`、`UploadSizeGuardAcceptanceTest` 4 条 | 真实 multipart：10 MB → 302 + 对象 +1；10 MB+1 → 413 + 对象不增 |
| R-10 | 上传类型白名单 | 达成 | E1 `FileAcceptanceTest#uploadRejectsNonWhitelistedAndMismatchedTypes`、`#b01SingleSourceConsistency`（8 类样本 201）；E3 `raw/S-06-upload-matrix.txt` | 5 类 BAD_TYPE + 6 类 BAD_NAME 全拒，对象数不增；`forged`/`leading-dot` 两行即 O-01/O-02 |
| R-11 | 存储隔离与随机名 | 达成 | E1 `UnknownPathAcceptanceTest` 3 条（TC-R11）；E3 `raw/S-07-encryption.txt`（`storage_key=c0315a…`，64 hex、不含原名）；E4 `StorageService` 根内路径断言 | 直连对象地址返回 403/404/302 且 0 字节；绝对路径 0 命中 |
| R-12 | 文件列表与分页 | 达成 | E1 `FileAcceptanceTest#listPaginatesTwentyPerPageAndHidesOtherUsersFiles` | 造 25 个文件：第 1 页 20、`total=25`、他人文件 0 |
| R-13 | 下载一致性 | 达成 | E1 `FileAcceptanceTest#uploadThenDownloadRoundTripsBytes`、`CryptoAcceptanceTest#downloadMatchesUploadedSha256`；E3 `raw/S-07-encryption.txt` 尾段 | 下载 SHA-256 与上传前一致，长度等于文件大小 |
| R-14 | 删除文件 | 达成 | E1 `FileAcceptanceTest#deleteIsOwnerOnlyAndRemovesObject` | 非所有者 403、所有者 204、再下载 404、对象 −1 |
| R-15 | 元信息展示 | 达成 | E1 `FileAcceptanceTest#detailExposesFiveMetadataItemsOnly`、`AuditAcceptanceTest#auditNeverContainsSecretsOrFileContent`、`PageAcceptanceTest#adminUsersApiReturnsPublicFieldsOnly` | 5 项一致；源码/响应中存储路径、密钥 0 命中 |
| R-16 | 路径穿越防护 | 达成 | E1 `FileAcceptanceTest#uploadRejectsNonWhitelistedAndMismatchedTypes`；E3 `raw/S-12-traversal.txt`（10 名全 400，`objects before=23 after=23`，`outside_root=0`）；E4 `SafeFileName` | 根外写入 0 次 |
| R-17 | 同名文件不覆盖 | 部分达成 | E4 DDL `files` 结构 + `StorageService` 每次随机名 | **缺口**：无“同名 2 次上传”用例（TC-R17 标自动化但未落地）；`c08` 只证加密层 nonce，不是上传 |
| R-18 | 对象级授权 | 达成 | E1 `AclAcceptanceTest#nonOwnerGetsSame403AsMissingFile`、`#adminCannotDownloadFileContent`、`#granteeCannotRegrantAndNonOwnerCannotGrant` | 10 id × 4 动作 = 40 次 0 成功；403 与“文件不存在”逐字节相同 |
| R-19 | 共享授权授予 | 达成 | E1 `AclAcceptanceTest#grantDownloadAllowsGranteeToDownload`、`#granteeCannotRegrantAndNonOwnerCannotGrant` | 授予后接收者下载 SHA 一致；非所有者授予、接收者转授各 5 次 403 |
| R-20 | 撤销授权即时生效 | 部分达成 | E1 `AclAcceptanceTest#revokeBlocksNextAccessImmediately` | 撤销后 403 + 审计已验；**缺口**：“在途下载仍成功”未验（需并发，MockMvc 单线程无法表达） |
| R-21 | 授权有效期 | 达成 | E1 `AclAcceptanceTest#expiredGrantIsDenied` | 以 DB 过期时间构造 59 s / 61 s 两侧，61 s 后 403 |
| R-22 | 角色权限边界 | 达成 | E1 `PageAcceptanceTest#normalUserGets403BeforePageValidationOnAdminPages`、`AclAcceptanceTest#adminCannotDownloadFileContent`、`AuditAcceptanceTest#normalUserCannotQueryAuditLogs` | 4 个管理端地址 403/重定向、0 条数据；管理员越权下载 403 + 审计 +1 |
| R-23 | AES-GCM 加密存储 | 达成 | E1 `CryptoAcceptanceTest#storedObjectHasNoPlaintextHeaderOrMarker`、`#tamperedCiphertextFailsDownload`、`CleanupCCryptoAcceptanceTest#c01/c02/c03`；E3 `raw/S-07-encryption.txt` | 明文 0 命中、前 16 字节与原文不同、解密下载 SHA 一致、长度 = 明文 + 28 |
| R-24 | nonce 唯一 | 部分达成 | E1 `CleanupCCryptoAcceptanceTest#c08NonceUniqueness1000` | 1000 次加密 nonce 去重仍 1000、长度正确；**缺口**：“1000 份密文各自可独立解密”未逐份断言（只抽样 `c01/c02/c03`） |
| R-25 | 主密钥注入 | 达成 | E2 `CleanupCCryptoAcceptanceTest#c05ProcessStartupFailsWithSingleFrozenMessage`（真实进程 5 类非法 key → exit 1）、`#c05MasterKeyMatrix`；E3 `docs/reviews/evidence/P4-cleanup-C-fix/**` | 缺主密钥启动失败且只 1 条冻结消息；仓库/配置密钥字面量 0 处 |
| R-26 | 完整性校验 | 达成 | E1 `CryptoAcceptanceTest#tamperedCiphertextFailsDownload`、`CleanupCCryptoAcceptanceTest#c02TamperingAtThreePositions`、`CleanupBNegotiationAcceptanceTest#b09TamperedObjectHasBoth409Shapes`、`AuditCommitOrderAcceptanceTest` | 三位置篡改均 409、0 字节返回、审计留痕；失败请求也不丢审计 |
| R-27 | 敏感数据不落日志 | 达成 | E2 `CleanupCCryptoAcceptanceTest#c07NoSensitiveMaterialInLogsOrErrorBodies`、C-3 扫描（4 文件 19910 行 0 命中）；E3 `raw/S-01-password-hashes.txt` | 口令/令牌/主密钥/正文片段 0 命中；异常页 0 栈帧（C-1 冻结消息） |
| R-28 | SQL 注入防护 | 达成 | E3 `raw/S-02-sqli.txt`（10 payload 绕过 0 次）；E4 MyBatis `#{}` 参数化 + 无字符串拼接 | **无 JUnit 用例**：本题以 P5 手工脚本取证，与 A4“未自动化”一致 |
| R-29 | XSS 输出编码 | 达成 | E1 `PageAcceptanceTest#maliciousFileNameIsEscapedOnTheListPage`；E3 `raw/S-03-xss.txt:11`（CSP 头原文、alert 0、文本化） | 3 类 payload 全部文本化显示 |
| R-30 | CSRF 防护 | 部分达成 | E1 `AuditAcceptanceTest#csrfDeniedRequestIsAuditedAsCsrf`（无 token 1 次 → 403 + 1 条审计）；E3 `raw/S-04-csrf.txt`（4 次 403、文件仍在、grants 0） | **缺口**：“各 20 次共 40 次”连打未做（台账 A4 明确未自动化）；现有证据是 4 次手工 + 1 次自动化 |
| R-31 | 安全 Cookie 与响应头 | 部分达成 | E3 `raw/S-04-csrf.txt:13`、`raw/S-09-session.txt:16`：`Set-Cookie: JSESSIONID=***; Path=/; HttpOnly; SameSite=Lax`；`raw/S-03-xss.txt:11`：CSP 头；E4 `SecurityConfig.java:116-119`（`frameOptions().deny()`、CSP、referrerPolicy） | **缺口**：`nosniff`、`X-Frame-Options` 无响应头原始记录（只有配置审查），3 类头只实测到 CSP |
| R-32 | 会话生命周期 | 部分达成 | E1 `AuthEpochAcceptanceTest`、`SessionRegistryRaceUnitTest`（TC-R02c）；E3 `raw/S-09-session.txt:13`（预置 Cookie 仍 401） | 登录前后 id 变化、旧会话失效已验；**缺口**：“空闲 29 分正常 / 30 分 01 秒被拒”未实测（走 Spring 默认 30 min，`application.yml` 未显式配） |
| R-33 | 审计记录 | 达成 | E1 `AuditAcceptanceTest#adminAuditQueryReturnsFiveRequiredElements`、`#auditNeverContainsSecretsOrFileContent`、`unit/AuditFailOpenTest`（词表 + 脱敏 + fail-open） | 5 要素齐全；口令/令牌 0 命中；非法词表事件被丢弃 |
| R-34 | 审计查询权限 | 达成 | E1 `AuditAcceptanceTest#normalUserCannotQueryAuditLogs`、`#auditQueryIsItselfAudited` | 普通用户 403 + 0 条；管理员每次查询 +1 条 `AUDIT_QUERY` |

**R 小结：达成 27 / 部分达成 7 / 未达成 0（34 行）。**

## 二、非功能需求 NFR-01…08（8 行）

| 编号 | 需求 | 判定 | 证据（等级：实测 / 文件） | 说明（缺口 / 原因） |
|---|---|---|---|---|
| NFR-01 | 20 并发 10 分钟：5xx = 0、失败率 ≤ 1% | 达成 | E2 `docs/evidence/P5-nfr01-summary.md` + `raw/P5-nfr01-summary.json`：2965 请求 / 0 失败 / 0 5xx / 600 s；复核轮 297 请求 / 0 失败 | 余量充足（失败率 0% vs 1% 门槛） |
| NFR-02 | 列表 p95 ≤ 800 ms、登录 ≤ 1000 ms、10 MB 下载 ≤ 5 s | 达成 | E2 `docs/evidence/P5-nfr02-summary.md`：p95 7.23 / 159.14 / 360.35 ms（各 n=100 全 200） | 最紧的一项是登录（159 ms / 1000 ms，约 6× 余量） |
| NFR-03 | 1000 账户 + 5000 文件：列表 p95 ≤ 1000 ms | **未达成（未验证）** | 无 | **未造数实测**：`P5-nfr02-summary.md:45` 明写“未在本卡范围，未测”。报告必须写“未验证”，不得写“满足” |
| NFR-04 | Chrome / Edge / Firefox ≥ 120、1280×720、6 流程 100% | 部分达成 | E2 Edge 158 独立 64/64、C-2 403 DOM 截图 SHA 一致；Firefox 施工侧 40/40；六流程在 Edge/Firefox 走通 | **缺口**：Chrome 未测——用户 2026-11-26 决定暂缓（环境问题，非代码）；2/3 浏览器实测 |
| NFR-05 | 30 分钟 0 崩溃、重启数据 100% 可读、冷启动 ≤ 30 s、`/health` 200 | 部分达成 | E2 NFR-01 600 s / 0 崩溃；C-1 冷启动（独立 JVM）+ `/health` 200；F-5 清库前后对象/审计归零 | **缺口**：无单列“30 分钟观察脚本”与“重启后逐文件比对”取证，靠 NFR-01 + C-1 间接覆盖 |
| NFR-06 | 依赖单向、核心安全模块覆盖 ≥ 80% / 整体 ≥ 60%、编译警告 0 | 部分达成 | E1 `CleanupBNegotiationAcceptanceTest#b08ScopeGuard`（111 行 SHA-256 基线，`src/main` 无越层新增）；全量构建 0 编译 WARNING | **缺口**：未接 JaCoCo（加插件要改 `pom.xml`，本卡禁改），覆盖率无报告 |
| NFR-07 | 新机按 README ≤ 60 分钟跑起来 | **未达成（未验证）** | 无 | README 在 P7 交付，交付前无法计时；P7 交付后由人工计时一次，通过则回改本表 |
| NFR-08 | 仓库密钥 0、缺主密钥启动失败 | 达成 | E2 C-1 5 类非法 key → exit 1 + 冻结消息 1 次；C-3 扫描 4 文件 19910 行密钥 0 命中；E1 `c05MasterKeyMatrix` | 仓库/配置 0 字面量；启动失败信息不含 key |

**NFR 小结：达成 3 / 部分达成 3 / 未达成 2（8 行）。**

## 三、安全需求 S-01…S-13（13 行）

| 编号 | 威胁 | 判定 | 证据（等级：原始输出） | 说明 |
|---|---|---|---|---|
| S-01 | 口令可被还原 | 达成 | E3 `docs/evidence/S-01.md` + `raw/S-01-password-hashes.txt` | 库中全为 BCrypt 形态；明文检索 0 命中 |
| S-02 | SQL 注入 | 达成 | E3 `docs/evidence/S-02.md` + `raw/S-02-sqli.txt` | 10 payload 进登录/搜索，绕过 0 次、SQL 异常信息 0 条 |
| S-03 | XSS | 达成 | E3 `docs/evidence/S-03.md` + `raw/S-03-xss.txt` | 3 payload 文本化、`alert` 0、CSP 头在 |
| S-04 | CSRF | 达成 | E3 `docs/evidence/S-04.md` + `raw/S-04-csrf.txt` | 无/错令牌均 403、数据 0 变化、每次留审计；`SameSite=Lax` 为第二道 |
| S-05 | 越权访问（IDOR） | 达成 | E3 `docs/evidence/S-05.md` + `raw/S-05-idor.txt` | 他人对象 40 次 0 成功；响应体与“不存在”同体 |
| S-06 | 恶意上传 | 达成 | E3 `docs/evidence/S-06.md` + `raw/S-06-upload-matrix.txt` | 类型/双扩展/内容不符/超大/穿越名全拒；2 项判据措辞差异记 O-01/O-02 |
| S-07 | 磁盘明文 | 达成 | E3 `docs/evidence/S-07.md` + `raw/S-07-encryption.txt` | 落盘无明文、nonce 前缀、长度 = 明文 + 28 |
| S-08 | 数据篡改 | 达成 | E3 `docs/evidence/S-08.md` + `raw/S-08-integrity.txt` | 1 字节篡改必 409、0 字节返回、审计 +1 |
| S-09 | 会话固定/劫持 | 达成 | E3 `docs/evidence/S-09.md` + `raw/S-09-session.txt` | 登录换 id、预置 Cookie 不被继承（401）、HttpOnly + SameSite |
| S-10 | 审计缺失/篡改 | 达成 | E3 `docs/evidence/S-10.md` + `raw/S-10-audit.txt` | 7 类事件全覆盖、5 要素齐、失败请求也留痕 |
| S-11 | 暴力破解/枚举 | 达成 | E3 `docs/evidence/S-11.md` + `raw/S-11-bruteforce.txt` | 5 次锁 5 分钟；锁定态不泄露账号是否存在 |
| S-12 | 路径穿越 | 达成 | E3 `docs/evidence/S-12.md` + `raw/S-12-traversal.txt` | 10 恶意名全 400；`objects before=after=23`、`outside_root=0` |
| S-13 | 密钥配置泄漏 | 达成 | E3 `docs/evidence/S-13.md` + `raw/S-13-secrets.txt` | 仓库/日志/错误页 0 命中；缺 key 启动失败单条消息 |

**S 小结：达成 13 / 部分达成 0 / 未达成 0（13 行）。**

## 四、总计与报告写法建议

| 域 | 行数 | 达成 | 部分达成 | 未达成 |
|---|---|---|---|---|
| R | 34 | 27 | 7 | 0 |
| NFR | 8 | 3 | 3 | 2 |
| S | 13 | 13 | 0 | 0 |
| **合计** | **55** | **43（78.2%）** | **10（18.2%）** | **2（3.6%）** |

报告 8.5 的段落建议分三句写，避免读者误读：

1. **有证据**：55/55 条需求都能指到自动化用例、真实 HTTP 实测、手工攻击原始输出或带行号的代码审查，覆盖率 100%。
2. **完全达成**：43/55（78.2%）；其中功能需求 27/34、安全需求 13/13 全达成，非功能需求 3/8。
3. **未达成/部分达成**：2 条未达成**都是“没有测”，不是“测了不过”**——NFR-03 未造 1000/5000 数据量，NFR-07 依赖 P7 才交付的 README；10 条部分达成的具体缺口见上表“说明”列。

> 一行都不许并：报告里若把“部分达成”写成“达成”，或把“未验证”写成“满足”，就是 8.6 里要复盘的“夸大”类问题。
