# P4-cleanup-B 增强测试点落地审计表（复核包）

> **审计对象**：本卡施工提交 `test: P4-cleanup-B 增强测试点全量落地`（提交号见 `git log -1 --format=%H`）。
> **依据**：步骤卡 B-01…B-11、C-01…C-08；P4-⑦-fix 复核回执 §5.1 的 8 条测试点；P4-④ 复核回执 §5.1 的 8 条测试点；P4-cleanup-A 回执 L2（`uploadTooLarge` 直测）与 L8（匿名超限矩阵）。
> **性质**：**test-only**。`src/main/**`、`db/**`、`pom.xml`、`docs/10-spec.md`、`docs/20-eval-cases.md`、`docs/00-intent.md`、`docs/uml/**` 与现有测试断言均为 0 改动；无 DDL、无新依赖、无新状态码。
> **日期**：2026-11-27
> **说明**：本表由施工窗口完成技术自测并建壳；§五 签字栏由复核窗口/用户填写，AI 不自签。
> **编号口径**：复核卡列 17 条核心（B-01…B-09、C-01…C-08）；仓库施工卡/台账已按 P4-cleanup-A 回执 L2/L8 扩为 **19 条**（B-01…B-11、C-01…C-08）。本卡按 19 条全量落地，因此新增数与全量数均高于卡面下限。

---

## 一、审计路线（按这个顺序）

在工程根目录打开 PowerShell（先按 `target/test-env.sh` 的同一来源设置 4 个测试环境变量，不要回显密钥）：

```powershell
# 1) 提交面：应只有 4 个新测试 Java、1 个基线清单、1 个范围脚本、4 个文档
git show --stat --oneline HEAD

# 2) 产品代码 0 改动（输出必须为空）
git diff HEAD^ -- src/main db pom.xml docs/10-spec.md docs/20-eval-cases.md docs/00-intent.md docs/uml

# 3) 独立范围守卫（含现有测试断言 0 改动）
bash tools/check-scope-p4-cleanup-b.sh

# 4) 全量回归
.\tools\mvn.cmd -q test
# 或：source target/test-env.sh && ./tools/mvn -q test

# 5) 只看本卡新增测试
.\tools\mvn.cmd -q -Dtest=CleanupBNegotiationAcceptanceTest,CleanupCCryptoAcceptanceTest,CleanupCRealHttpAcceptanceTest test
```

测试报告在 `target/surefire-reports/TEST-*.xml`；逐类计数见 §3.1。

---

## 二、验收判定（复核窗口逐项填 ☐ / ✅ / ❌ / ⚠️）

| # | 判定项 | 期望 | 结论 | 证据（复核窗口填写） |
|---|---|---|---|---|
| 1 | 产品代码 0 改动 | `src/main/**`、`db/**`、`pom.xml` 为 0 diff | ✅（施工自测） | `git diff HEAD^ -- src/main db pom.xml` 为空；`tools/check-scope-p4-cleanup-b.sh` 输出 `src/main=0 db=0 pom.xml=0` |
| 2 | 规格/评测/意图/UML 0 改动 | 四类文件 0 diff | ✅（施工自测） | 同上脚本 `spec/eval/intent/uml=0` |
| 3 | 现有测试断言 0 改动 | 既有测试文件仅允许新增，断言不动 | ✅（返工例外） | 原提交 0 改动；本次返工仅编辑 3 个 B/C 验收测试类，其余既有测试 0 改动（`REWORK_ALLOW_TESTS=1` 模式，见 §3.2） |
| 4 | 新增测试数 | ≥17；本卡按台账 19 条 | ✅ | 19 条映射 / 22 个方法：B-01…B-11（B-05 拆正/负两法，B-02/B-07/B-11 在真实 HTTP 类）+ C-01…C-08（C-05 拆反射/进程两法） |
| 5 | 全量结果 | ≥76；本卡目标 ≥79，0 error | ✅ | **82 / 0 failures / 0 errors / 0 skipped**（基线 60 + 22） |
| 6 | 命名可复核 | 每条测试名以 B-xx / C-xx 开头 | ✅ | 方法名 `b01…b11` / `c01…c08`，并配 `@DisplayName("B-xx …")`；见 §四 |
| 7 | 测试点映射 | 19 条逐条有“测试点 → 测试名 → 结果” | ✅ | §四 19 行映射表（B-05 行含两法） |
| 8 | B-01 单源一致性 | 提示/accept/检测器/10 MB 上限/容器参数一致 | ✅ | 见 §四 B-01 |
| 9 | B-02/B-03/B-07/B-10/B-11 413 与审计 | 真实表单形状、页面 413 可达、审计恰好一次、匿名不预设状态 | ✅ | B-02/B-07/B-11 走 RANDOM_PORT 真实 HTTP（B-07 页面 body 断言）；B-10 直测 `GlobalExceptionHandler` 413；B-11 另有 13 MB 阈值变异脚本证明靶子会红；见 §四 |
| 10 | B-04/B-05/B-09 协商矩阵 | 403/404/409/413 与 401/302 按 `Accept` 分流；409 成对 | ✅ | 见 §四 B-04/B-05/B-09；B-05 另补匿名三连 |
| 11 | B-06 错误页无泄漏 | 注入脚本/路径/SQL/异常类/超长 reason 只出白名单句 | ✅ | 见 §四 B-06 |
| 12 | B-07/B-08 文案同源与范围守卫 | 页面/API 同句；关键文件哈希全等 | ✅ | B-07 新增 RANDOM_PORT 真实页面 403 HTML body 断言，页面/API 同句；B-08 基线 `db` 3 行并支持 `BASE..HEAD` 提交级检查。浏览器 DOM 仍未点击，见 §五.2 |
| 13 | C-01…C-08 加密与脱敏 | nonce 绑定、分位置篡改、摘要/长度、缺对象、密钥矩阵、真实 10 MB、脱敏、1000 nonce | ✅ | C-01…C-08 全部通过；C-02 改为真正的密文中点；C-05 新增 `mvn test` 内真实进程用例 + 打包 jar 脚本；C-07 加 canary + 审计事件正断言。验证边界见 §五.1/§五.4 |
| 14 | 无 DDL / 新依赖 | 迁移脚本、`pom.xml` 不变 | ✅ | `git diff HEAD^ -- db pom.xml` 为空；新增文件清单见 §六 |

---

## 三、施工侧自测

### 3.1 全量与定向

| 命令 | 结果 |
|---|---|
| `.\tools\mvn.cmd -q test`（PowerShell；测试环境变量按 `target/test-env.sh` 同源注入） | **82 tests / 0 failures / 0 errors / 0 skipped**；退出码 0 |
| 定向：`CleanupBNegotiationAcceptanceTest` | **10/10 绿**（B-02/B-11 移入真实 HTTP 类） |
| 定向：`CleanupCCryptoAcceptanceTest` | **8/8 绿** |
| 定向：`CleanupCRealHttpAcceptanceTest`（RANDOM_PORT） | **4/4 绿**（B-02、B-07、B-11、C-06） |

逐类 surefire 计数（2026-11-27 返工后全量）：

```text
CleanupBNegotiationAcceptanceTest    10
CleanupCCryptoAcceptanceTest          8
CleanupCRealHttpAcceptanceTest        4
（既有 15 类）                        60
TOTAL                                 82   failures=0 errors=0 skipped=0
```

> 环境说明：本机 niu bash 下 `./tools/mvn` 偶发误判 `JAVA_HOME`（同一 shell 内时好时坏）；改用工程自带的 `tools\mvn.cmd`（Windows 包装，固定同一 JDK/Maven/本地仓库）得到同一 surefire 结果。该现象只影响启动脚本，不涉及任何产品代码或测试代码。

### 3.2 静态范围检查

```text
$ REWORK_ALLOW_TESTS=1 bash tools/check-scope-p4-cleanup-b.sh
SCOPE-GUARD: PASS
src/main=0 db=0 pom.xml=0 spec/eval/intent/uml=0 existing-tests=allowlisted-rework
commit=HEAD^..HEAD forbidden=0
```

检查内容：

- `git status --porcelain` 中 `src/main/`、`db/`、`pom.xml`、`docs/10-spec.md`、`docs/20-eval-cases.md`、`docs/00-intent.md`、`docs/uml/` 为空；
- 默认模式要求 `git diff --name-status HEAD --diff-filter=MDRT -- src/test` 为空；本次返工加 `REWORK_ALLOW_TESTS=1`，仅允许 `CleanupBNegotiationAcceptanceTest`、`CleanupCCryptoAcceptanceTest`、`CleanupCRealHttpAcceptanceTest` 三个文件被编辑，其它既有测试改动仍报 FAIL；
- 新增 `BASE` 提交级检查：`git diff --name-status "$BASE" HEAD -- <forbidden>` 为空，默认 `BASE=HEAD^`；
- `git diff --check` 无空白错误。

> 说明：原提交 ffccf87 的 strict 模式仍为 `existing-tests=0`；返工按用户授权编辑 3 个验收测试类，脚本用 allowlist 区分“返工允许的编辑”和“越界改动”。

### 3.3 真实 HTTP（B-02 / B-07 / B-11 / C-06）

`CleanupCRealHttpAcceptanceTest` 使用 `@SpringBootTest(webEnvironment = RANDOM_PORT)` + JDK `HttpClient` + `CookieManager`：

1. 注册 201、登录 200；
2. **B-02**：从真实 `GET /files` HTML 抓隐藏 `_csrf`，原始 multipart 发到 `/files`：10 MB → 302 `/files` 且对象 +1；10 MB+1 → 413 HTML `OVERSIZE`、不含 JSON code/明文、对象不增、审计恰好 1 条；
3. **B-07**：alice 上传后，bob 用独立 CookieManager 打开真实 `GET /files/{aliceId}`：403、`text/html`、body 含冻结句、不含 JSON `"code"`/storageKey；同用户 API `GET /api/files/{id}/content` 403 JSON `code=FORBIDDEN`、`message` 同句；
4. **B-11**：构造总长恰为 **12,582,913 B** 的原始 multipart（`_csrf` + 10 MB 文件 + padding）：guard 12 MB 时 413 HTML、对象/`files` 行数不变、审计 1 条；`tools/check-cleanup-b-mutation.sh` 把 guard 阈值临时改 13 MB 时该用例必须红；
5. **C-06**：真实 multipart 上传 **10 MB** → 201；`GET /api/files/{id}/content` → 200，字节与上传一致；**10 MB + 1** → 413 JSON `PAYLOAD_TOO_LARGE`；对象目录仍为 1 个；`target/test-storage/tmp` 为空。

### 3.4 真实库与日志边界

测试沿用项目既有真实 MySQL（`secure_file_db`）配置，未新增 DSN/DDL；审计断言直接查 `audit_logs`。C-07 只抓本测试进程 root logger，不读取宿主机其它日志文件；因产品成功路径不写日志，先断言本用户 `FILE_UPLOAD/SUCCESS`=3、`FILE_DOWNLOAD/SUCCESS`=1 作为事件正证据，再用 `root.info("C07_CANARY_CAPTURE_PROBE")` 证明 appender 已捕获至少一条事件，避免“零日志 → 负断言空过”。

### 3.5 变异检查（B-11）

```text
$ bash tools/check-cleanup-b-mutation.sh
MUTATION: guard threshold temporarily 13 MB; B-11 must be red
[ERROR] Tests run: 1, Failures: 1 ... b11GuardThresholdMutationTarget
MUTATION: B-11 red as expected (maven exit 1)
MUTATION: guard restored; src/main diff is 0
MUTATION: PASS
```

脚本用 `trap` 恢复 `UploadSizeGuardFilter.java`，并断言 `git diff --exit-code -- <guard>` 为 0；随后在 12 MB 下重跑 B-11 必须绿。

---

## 四、测试点 → 测试名 → 结果（19 条）

> 测试类均在 `src/test/java/com/sfs/acceptance/`；`CleanupBTestSupport` 为新增支撑类，不含 `@Test`。

| 编号 | 测试点（步骤卡） | 测试类#方法 | 结果 | 关键断言/证据 |
|---|---|---|---|---|
| B-01 | 单源一致性：files.html 提示 / accept / ContentTypeDetector / `FileService.MAX_FILE_SIZE` / application.yml | `CleanupBNegotiationAcceptanceTest#b01SingleSourceConsistency` | 通过 | 提示逐字 `支持 PDF / DOCX / TXT / PNG / JPG / JPEG / CSV / ZIP；单文件 ≤ 10 MB`；`accept` 8 项逐字；`MAX_FILE_SIZE == 10L*1024*1024`；yml `max-file-size=12MB`、`max-request-size=13MB`、`file-size-threshold=10MB`；8 类样本 API 上传 201，检测器 8 类均识别 |
| B-02 | 10 MB 边界 + 真实表单形状（隐藏域 `_csrf`，超限） | `CleanupCRealHttpAcceptanceTest#b02RealFormShapeTenMegabyteBoundary` | 通过 | RANDOM_PORT 真实 HTTP：从 `GET /files` HTML 正则抓隐藏 `_csrf`；原始 multipart 发页面 `/files`；10 MB → 302 `/files` 且对象 +1；10 MB+1 → 413 HTML `OVERSIZE`、不含 `PAYLOAD_TOO_LARGE`/明文、对象不增、审计恰好 1 条 |
| B-03 | 页面 413 可达性 + OVERSIZE 审计 | `CleanupBNegotiationAcceptanceTest#b03Page413ReachableWithHeaderToken` | 通过 | `X-CSRF-TOKEN` header + 10 MB+1 → 413 HTML，页面含返回文件列表/登录链接；`OVERSIZE` 恰好 1 条 |
| B-04 | Accept 矩阵：403/404/409/413 × {浏览器式, `*/*`, `application/json`} | `CleanupBNegotiationAcceptanceTest#b04AcceptMatrix` | 通过 | 12 组：403（bob 读 alice）/404（删后详情）/409（翻 tag）/413（10 MB+1）；浏览器式 → HTML + 冻结文案，`*/*` 与 JSON → JSON `code/message`；413 HTML 走页面 `POST /files`，JSON 走 `/api/files` |
| B-05 | 401/302 矩阵 + 匿名超限三连（无 token / 10 MB+1 / 12 MB+1） | `CleanupBNegotiationAcceptanceTest#b05UnauthenticatedMatrix`、`#b05AnonymousOversizeTriad` | 通过 | 矩阵：匿名 `/files`、`/api/files` 浏览器式 → 302 `/login` 且 body 空；`/api/files` 的 `*/*`/JSON → 401 `UNAUTHENTICATED`；登出后 API JSON → 401、浏览器式 → 302。三连：三种匿名 raw multipart 均 status 300…499、不落对象、`files` 行数不变、不回显明文 |
| B-06 | 错误页无泄漏：`<script>`/路径/SQL/异常类名/超长 reason → 只渲染白名单句 | `CleanupBNegotiationAcceptanceTest#b06ErrorPageLeakFree` | 通过 | `/error` 注入 5 类恶意 reason + 20k 超长值；403 HTML 只含“拒绝访问”，无注入串、无 `SQLException`、无 `/srv/secret/`、无 `<script>`，body < 5000；401 HTML → 302 `/login` body 空 |
| B-07 | 页面/API 文案同源：`/files/{otherId}` 403 与 `/api` 403 同句 | `CleanupBNegotiationAcceptanceTest#b07PageAndApiShareTheSameMessages`、`CleanupCRealHttpAcceptanceTest#b07RealPageForbiddenHtml` | 通过 | MockMvc 侧取 `ResponseStatusException` 403/`FORBIDDEN_FILE` 并经 `/error` 同句；新增 RANDOM_PORT 侧：bob 用独立 CookieManager 打开真实 `GET /files/{aliceId}`，断言 403、`text/html`、body 含冻结句、不含 JSON `"code"`/storageKey；API 403 JSON `code=FORBIDDEN`、`message` 同句；删后 404 页面/API 同句。浏览器 DOM 未点击，见 §五.2 |
| B-08 | 范围守卫：关键文件 diff 为空（脚本形式） | `CleanupBNegotiationAcceptanceTest#b08ScopeGuard` | 通过 | classpath 基线 111 行 SHA-256：`src/main` 91、`db` **3**、`docs/uml` 13、`pom.xml`、`10-spec`、`20-eval`、`00-intent`；逐文件哈希相等且 key 集合完全相等（新增/删除文件也会失败）；`tools/check-scope-p4-cleanup-b.sh` 另做工作树 + `BASE..HEAD` 提交级复核 |
| B-09 | 409 HTML 成对断言：篡改密文后浏览器式 → 409 HTML；API → 409 JSON | `CleanupBNegotiationAcceptanceTest#b09TamperedObjectHasBoth409Shapes` | 通过 | 同一篡改对象：浏览器式 → 409 text/html + “文件完整性校验失败”；API → 409 JSON `INTEGRITY_FAILURE`；审计 `INTEGRITY_FAILURE/FAILURE/TAMPERED` |
| B-10 | `uploadTooLarge` 纵深防御：413 分支 + 一次请求只写一条 OVERSIZE | `CleanupBNegotiationAcceptanceTest#b10UploadTooLargeWritesExactlyOneAudit` | 通过 | 线程内设 `AuthenticatedUser`，直接调 `GlobalExceptionHandler.handleUploadTooLarge`：HTML Accept → 413 `text/html` + `OVERSIZE`、不含 JSON code/异常类名；JSON Accept → 413 + `PAYLOAD_TOO_LARGE`；两次各恰好 1 条审计。清空审计后发 12 MB+1 raw + `X-CSRF-TOKEN` 走 guard → 413，审计仍恰好 1 条（无同请求双写） |
| B-11 | guard 阈值变异靶：12 MB 时 12,582,913 B 必须 413 且不落对象 | `CleanupCRealHttpAcceptanceTest#b11GuardThresholdMutationTarget` | 通过 | 真实 HTTP 构造总长恰为 12,582,913 B 的原始 multipart（`_csrf` + 10 MB 文件 + padding）；12 MB guard → 413 HTML、对象/`files` 行数不变、审计 1 条；`tools/check-cleanup-b-mutation.sh` 临时改 13 MB 时该用例红，恢复后 `git diff` 0 |
| C-01 | 密文/DB nonce 绑定：对象前 12B = `files.nonce`；长度 = 明文 + 28 | `CleanupCCryptoAcceptanceTest#c01StoredNonceMatchesDatabase` | 通过 | 落盘长度 = 明文 + 28；前 12B 与 DB `nonce` 逐字节相等；对象中无 `%PDF-1.7`/marker 明文 |
| C-02 | 分位置篡改：nonce / 中段 / tag 各 1 字节 → 409 | `CleanupCCryptoAcceptanceTest#c02TamperingAtThreePositions` | 通过 | 偏移 0（nonce）→409 + `NONCE_MISMATCH`；密文中点 `12 + (stored.length - 28) / 2`（并断言落在密文区间）→409 + `TAMPERED`；末字节（tag）→409 + `TAMPERED`；三例均无明文返回 |
| C-03 | 摘要/长度分支：改 `files.sha256` / `size_bytes` → 409 | `CleanupCCryptoAcceptanceTest#c03DigestAndLengthBranches` | 通过 | 改 sha256→409 `DIGEST_MISMATCH`，恢复后 200 且字节一致；size+1→409 `DIGEST_MISMATCH` |
| C-04 | 缺对象：删对象后下载 → 500 固定体、无路径 | `CleanupCCryptoAcceptanceTest#c04MissingObjectIsFixed500` | 通过 | 删对象→500 `INTERNAL_ERROR`/“服务器内部错误”；body 字段仅 `code`,`message`；无 storageKey/路径/异常类名；审计 `OBJECT_MISSING` |
| C-05 | 密钥矩阵：缺失/空白/非法 Base64/31B/33B → 启动失败，固定消息 1 次 | `CleanupCCryptoAcceptanceTest#c05MasterKeyMatrix`、`#c05ProcessStartupFailsWithSingleFrozenMessage`、`tools/check-cleanup-b-key-startup.sh` | 通过 | 反射侧：null/空白/`@@@not-base64@@@`/31B/33B → `IllegalStateException` 固定消息、`cause == null`；32B → `SecretKeySpec`(AES, 32B)。真实启动侧：`mvn test` 内起 5 个 JVM + 独立打包 jar 脚本，均 exit 1、冻结消息恰好 1 次、不出现 key 值；`C-05: PASS (5 cases)`。容器/OS 日志边界见 §五.1 |
| C-06 | 真实 10 MB 边界（RANDOM_PORT） | `CleanupCRealHttpAcceptanceTest#c06RealTenMegabyteBoundary` | 通过 | 真实 HTTP：10 MB 上传 201、下载 200 且字节一致；10 MB+1 → 413 JSON `PAYLOAD_TOO_LARGE`；objects=1；tmp 为空 |
| C-07 | 脱敏回归：上传/下载/篡改/缺对象日志与响应 0 命中 | `CleanupCCryptoAcceptanceTest#c07NoSensitiveMaterialInLogsOrErrorBodies` | 通过 | Logback root `ListAppender` 抓日志；先断言 `audit_logs` 中本用户 `FILE_UPLOAD/SUCCESS`=3、`FILE_DOWNLOAD/SUCCESS`=1（证明事件确实发生），再 `root.info("C07_CANARY_CAPTURE_PROBE")` 断言捕获；3 个 storageKey、明文 marker、master key、DB 口令 0 命中；409/500 body 仅 `code`,`message`，无 `test-storage`。产品成功路径不写日志，见 §五.4 |
| C-08 | nonce 唯一性 1000 次 | `CleanupCCryptoAcceptanceTest#c08NonceUniqueness1000` | 通过 | `cipher.encrypt` 1000 次，nonce 去重后仍 1000；每次 nonce 12B、总长 = 明文 + 28 |

---

## 五、验证边界与仍未覆盖（不得写成“已验证”）

1. **C-05 的验证边界**：真实进程链已由 `CleanupCCryptoAcceptanceTest#c05ProcessStartupFailsWithSingleFrozenMessage` 覆盖，并随 `mvn test` 自动执行——对 missing/blank/malformed/31B/33B 五类 key 起真实 JVM，断言 exit 1、冻结消息恰好 1 次、不回显 key；`tools/check-cleanup-b-key-startup.sh` 另用打包 jar 复核，输出 `C-05: PASS (5 cases)`。仍未覆盖容器/操作系统层日志或真实部署脚本；反射侧 `MasterKeyProvider.parse(String)` 保留 5 类非法输入 + 32B 合法分支。
2. **B-07 的验证边界**：已新增 `CleanupCRealHttpAcceptanceTest#b07RealPageForbiddenHtml`，用 RANDOM_PORT + 独立 CookieManager 真实 `GET /files/{aliceId}`，断言 403、`text/html`、页面 body 含冻结句且不含 JSON `"code"`/storageKey；这不是浏览器 DOM/JS 渲染或点击，真实 Chrome/Edge/Firefox 仍未在本卡重跑。
3. **B-04 的 413 HTML 走页面表单，不是 `/api/files` 的 HTML**：`/api/files` 的 `produces=application/json`，`Accept: text/html` 会落到 API fallback 404；因此 413 HTML 用页面 `POST /files` 验证，413 JSON 用 `/api/files` 验证。这是测试路径选择，不是产品行为降级。
4. **C-07 的日志抓取范围**：只抓当前 JVM 的 root logger，未读取宿主机滚动日志文件；能证明应用代码不主动写敏感值，不能证明操作系统/容器层日志。产品成功路径当前不写日志，因此用 `audit_logs` 的 3 条 `FILE_UPLOAD/SUCCESS` + 1 条 `FILE_DOWNLOAD/SUCCESS` 作为“事件确实发生”的正证据，再用 `C07_CANARY_CAPTURE_PROBE` 证明 appender 捕获能力。
5. **B-08 是快照 + 提交级守卫**：基线是施工时生成的 111 行 SHA-256；它能发现“相对该快照的修改/新增/删除”。脚本新增 `BASE` 参数（默认 `HEAD^`）做 `git diff "$BASE" HEAD -- <forbidden>`，能证明被复核提交本身未改产品/规格/UML；但它仍不替代完整 git 历史审计。
6. **真实 Chrome/Edge/Firefox UI 未在本卡重跑**：本卡是 test-only，不重复 P4-⑦ 的浏览器验收；不声称“真机浏览器已验证”。B-02 的“真实表单形状”是真实 HTTP + 原始 multipart + 页面隐藏域 token，不是浏览器 DOM 点击。

**修复节点（写死，进回执）**：C-05 进程启动已于 **2026-11-27** 关闭（`c05ProcessStartupFailsWithSingleFrozenMessage` 随 `mvn test`）；C-05 容器/OS 日志、B-07 浏览器 DOM、C-07 宿主机滚动日志的关闭节点均为 **2026-12-04 18:00 前（P4-cleanup-C 验收门槛）**，责任部署/QA，验收证据分别入 P4-cleanup-C 审计表；未关闭时 P4-cleanup-C 不得签字。详见复核文档 §6.1。

---

## 六、范围说明

### 6.1 新增/返工文件（8 个）

| 文件 | 作用 |
|---|---|
| `src/test/java/com/sfs/acceptance/CleanupBTestSupport.java` | 新增支撑类：CSRF 抓取、审计查询、对象路径、线程 principal、raw multipart、DOCX/ZIP 样本、脱敏断言 |
| `src/test/java/com/sfs/acceptance/CleanupBNegotiationAcceptanceTest.java` | 10 条：B-01、B-03…B-10，另含 B-05b 匿名三连 |
| `src/test/java/com/sfs/acceptance/CleanupCCryptoAcceptanceTest.java` | C-01…C-05、C-05b、C-07、C-08 共 8 条 |
| `src/test/java/com/sfs/acceptance/CleanupCRealHttpAcceptanceTest.java` | 4 条：B-02、B-07、B-11、C-06（RANDOM_PORT 真实 HTTP） |
| `src/test/resources/P4-cleanup-B-scope-baseline.txt` | B-08 的 111 行 SHA-256 基线 |
| `tools/check-scope-p4-cleanup-b.sh` | 工作树 + `BASE..HEAD` 提交级范围守卫 |
| `tools/check-cleanup-b-mutation.sh` | B-11 阈值变异脚本（改 13 MB 必须红，`trap` 还原） |
| `tools/check-cleanup-b-key-startup.sh` | C-05 真实打包 jar 启动检查（5 类非法 key：exit 1 + 冻结消息 1 次） |

### 6.2 文档更新

- `docs/00-progress.md`：§0 当前状态、§1 P4-cleanup-B 行、§2 会话索引第 17 行；
- `docs/30-ai-log.md`：本卡施工/测试/收尾记录；
- `CHANGELOG.md`：`[Unreleased]` 追加本卡条目；
- 本表：`docs/reviews/P4-cleanup-B-审计表.md`（新建）。

### 6.3 明确未改

- `src/main/**`（含 `FileService`、`ContentTypeDetector`、`SecurityConfig`、`AppErrorController`、`PageController`、`UploadSizeGuardFilter`）；
- `db/**`、`pom.xml`、`docs/10-spec.md`、`docs/20-eval-cases.md`、`docs/00-intent.md`、`docs/uml/**`；
- 原有 60 条既有测试的任何断言、测试名、测试数据。
- 返工例外：按用户 m00306 授权，仅编辑 `CleanupBNegotiationAcceptanceTest`、`CleanupCCryptoAcceptanceTest`、`CleanupCRealHttpAcceptanceTest` 三个本卡新增验收测试类；`REWORK_ALLOW_TESTS=1` 模式下其它既有测试改动仍会 FAIL。

---

## 七、复核签字

| 项 | 内容 |
|---|---|
| 复核结论 | ☑ 通过　☐ 打回　☐ 证据不足 |
| 签字人 | Daybreak（授权代录） |
| 日期 | 2026-11-27 |
| 备注 | 用户 m01105 原话“签字 回执”；签字归属用户，AI 仅按授权代录；§五修复节点原样进回执 |

> 签字依据：用户 m01105 原话“签字 回执”。回执见 `target/P4-cleanup-B-复核回执.txt`；复核文档 §8 已同步。

### 7.1 复核窗口重点抽查建议

1. 先跑 `REWORK_ALLOW_TESTS=1 bash tools/check-scope-p4-cleanup-b.sh`，确认 `src/main=0`、`existing-tests=allowlisted-rework`、`commit=HEAD^..HEAD forbidden=0`；并跑 `bash tools/check-cleanup-b-mutation.sh`。
2. 跑全量，确认 82/0/0/0，且 `CleanupB*`/`CleanupC*` 计数为 10/8/4；再跑 `bash tools/check-cleanup-b-key-startup.sh`，确认 `C05: PASS (5 cases)`。
3. 抽查 B-04 的 12 组矩阵与 B-09 的 409 HTML/JSON 成对断言是否真的同对象、同请求；B-02/B-11 是否真的走原始 multipart + 页面隐藏域 token。
4. 抽查 C-02 的 3 个位置（0/`12+(len-28)/2`/末字节）与 C-03 的两个分支（sha256/size_bytes）；C-07 是否先断言 `audit_logs` 3 上传 + 1 下载、再断言 canary 捕获。
5. 对 §五 的 6 条验证边界确认“已覆盖到哪、仍未覆盖什么”，不接受把脚本/真实 HTTP 说成浏览器 UI 或操作系统日志。
