# P4-cleanup-B 增强测试点落地审计表（复核包）

> **审计对象**：本卡施工提交 `test: P4-cleanup-B 增强测试点全量落地`（提交号见 `git log -1 --format=%H`）。
> **依据**：步骤卡 B-01…B-11、C-01…C-08；P4-⑦-fix 复核回执 §5.1 的 8 条测试点；P4-④ 复核回执 §5.1 的 8 条测试点；P4-cleanup-A 回执 L2（`uploadTooLarge` 直测）与 L8（匿名超限矩阵）。
> **性质**：**test-only**。`src/main/**`、`db/**`、`pom.xml`、`docs/10-spec.md`、`docs/20-eval-cases.md`、`docs/00-intent.md`、`docs/uml/**` 与现有测试断言均为 0 改动；无 DDL、无新依赖、无新状态码。
> **日期**：2026-11-27
> **说明**：本表由施工窗口完成技术自测并建壳；§五 签字栏由复核窗口/用户填写，AI 不自签。
> **编号口径**：步骤卡列 17 条；仓库台账 `docs/00-progress.md` 已按 P4-cleanup-A 回执 L2/L8 扩为 **19 条**（B-01…B-11、C-01…C-08）。本卡按 19 条全量落地，因此新增数与全量数均高于卡面下限。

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
| 3 | 现有测试断言 0 改动 | 既有测试文件仅允许新增，断言不动 | ✅（施工自测） | `git diff --name-status HEAD --diff-filter=MDRT -- src/test` 为空 |
| 4 | 新增测试数 | ≥17；本卡按台账 19 条 | ✅ | 19 条：B-01…B-11（11）+ C-01…C-08（8） |
| 5 | 全量结果 | ≥76；本卡目标 ≥79，0 error | ✅ | **79 / 0 failures / 0 errors / 0 skipped**（基线 60 + 19） |
| 6 | 命名可复核 | 每条测试名以 B-xx / C-xx 开头 | ✅ | 方法名 `b01…b11` / `c01…c08`，并配 `@DisplayName("B-xx …")`；见 §四 |
| 7 | 测试点映射 | 19 条逐条有“测试点 → 测试名 → 结果” | ✅ | §四 19 行映射表 |
| 8 | B-01 单源一致性 | 提示/accept/检测器/10 MB 上限/容器参数一致 | ✅ | 见 §四 B-01 |
| 9 | B-02/B-03/B-10/B-11 413 与审计 | 真实表单形状、页面 413 可达、审计恰好一次、匿名不预设状态 | ✅ | 见 §四 B-02/B-03/B-10/B-11 |
| 10 | B-04/B-05/B-09 协商矩阵 | 403/404/409/413 与 401/302 按 `Accept` 分流；409 成对 | ✅ | 见 §四 B-04/B-05/B-09 |
| 11 | B-06 错误页无泄漏 | 注入脚本/路径/SQL/异常类/超长 reason 只出白名单句 | ✅ | 见 §四 B-06 |
| 12 | B-07/B-08 文案同源与范围守卫 | 页面/API 同句；关键文件哈希全等 | ✅／⚠️ | 文案同源通过；范围守卫通过。B-07 页面正文采用 resolved exception + `/error` 渲染验证，真实浏览器未点击，见 §五.2 |
| 13 | C-01…C-08 加密与脱敏 | nonce 绑定、分位置篡改、摘要/长度、缺对象、密钥矩阵、真实 10 MB、脱敏、1000 nonce | ✅／⚠️ | C-01/C-02/C-03/C-04/C-06/C-07/C-08 通过；C-05 为反射直测，真实启动子进程未覆盖，见 §五.1 |
| 14 | 无 DDL / 新依赖 | 迁移脚本、`pom.xml` 不变 | ✅ | `git diff HEAD^ -- db pom.xml` 为空；新增文件清单见 §六 |

---

## 三、施工侧自测

### 3.1 全量与定向

| 命令 | 结果 |
|---|---|
| `.\tools\mvn.cmd -q test`（PowerShell；测试环境变量按 `target/test-env.sh` 同源注入） | **79 tests / 0 failures / 0 errors / 0 skipped**；退出码 0 |
| 定向：`CleanupBNegotiationAcceptanceTest` | **11/11 绿** |
| 定向：`CleanupCCryptoAcceptanceTest` | **7/7 绿** |
| 定向：`CleanupCRealHttpAcceptanceTest`（RANDOM_PORT） | **1/1 绿** |

逐类 surefire 计数（2026-11-27 全量）：

```text
CleanupBNegotiationAcceptanceTest    11
CleanupCCryptoAcceptanceTest          7
CleanupCRealHttpAcceptanceTest        1
（既有 15 类）                        60
TOTAL                                 79   failures=0 errors=0 skipped=0
```

> 环境说明：本机 niu bash 下 `./tools/mvn` 偶发误判 `JAVA_HOME`（同一 shell 内时好时坏）；改用工程自带的 `tools\mvn.cmd`（Windows 包装，固定同一 JDK/Maven/本地仓库）得到同一 surefire 结果。该现象只影响启动脚本，不涉及任何产品代码或测试代码。

### 3.2 静态范围检查

```text
$ bash tools/check-scope-p4-cleanup-b.sh
SCOPE-GUARD: PASS
src/main=0 db=0 pom.xml=0 spec/eval/intent/uml=0 existing-tests=0
```

检查内容：

- `git status --porcelain` 中 `src/main/`、`db/`、`pom.xml`、`docs/10-spec.md`、`docs/20-eval-cases.md`、`docs/00-intent.md`、`docs/uml/` 为空；
- `git diff --name-status HEAD --diff-filter=MDRT -- src/test` 为空（现有测试无修改/删除/重命名）；
- `git diff --check` 无空白错误。

### 3.3 真实 HTTP（C-06）

`CleanupCRealHttpAcceptanceTest` 使用 `@SpringBootTest(webEnvironment = RANDOM_PORT)` + JDK `HttpClient` + `CookieManager`：

1. 注册 201、登录 200；
2. 真实 multipart 上传 **10 MB** → 201；
3. `GET /api/files/{id}/content` → 200，字节与上传一致；
4. 真实 multipart 上传 **10 MB + 1** → 413 JSON `PAYLOAD_TOO_LARGE`；
5. 对象目录仍为 1 个；`target/test-storage/tmp` 为空。

### 3.4 真实库

测试沿用项目既有真实 MySQL（`secure_file_db`）配置，未新增 DSN/DDL；审计断言直接查 `audit_logs`。C-07 只抓本测试进程 root logger，不读取宿主机其它日志文件。

---

## 四、测试点 → 测试名 → 结果（19 条）

> 测试类均在 `src/test/java/com/sfs/acceptance/`；`CleanupBTestSupport` 为新增支撑类，不含 `@Test`。

| 编号 | 测试点（步骤卡） | 测试类#方法 | 结果 | 关键断言/证据 |
|---|---|---|---|---|
| B-01 | 单源一致性：files.html 提示 / accept / ContentTypeDetector / `FileService.MAX_FILE_SIZE` / application.yml | `CleanupBNegotiationAcceptanceTest#b01SingleSourceConsistency` | 通过 | 提示逐字 `支持 PDF / DOCX / TXT / PNG / JPG / JPEG / CSV / ZIP；单文件 ≤ 10 MB`；`accept` 8 项逐字；`MAX_FILE_SIZE == 10L*1024*1024`；yml `max-file-size=12MB`、`max-request-size=13MB`、`file-size-threshold=10MB`；8 类样本 API 上传 201，检测器 8 类均识别 |
| B-02 | 10 MB 边界 + 真实表单形状（隐藏域 `_csrf`，超限） | `CleanupBNegotiationAcceptanceTest#b02TenMegabyteBoundaryWithHiddenCsrf` | 通过 | 从 `/files` 页面抓自动注入的 `_csrf`；10 MB 整 → 302 `/files` 且对象 +1；10 MB+1 → 413 HTML、对象不增、`OVERSIZE` 恰好 1 条 |
| B-03 | 页面 413 可达性 + OVERSIZE 审计 | `CleanupBNegotiationAcceptanceTest#b03Page413ReachableWithHeaderToken` | 通过 | `X-CSRF-TOKEN` header + 10 MB+1 → 413 HTML，页面含返回文件列表/登录链接；`OVERSIZE` 恰好 1 条 |
| B-04 | Accept 矩阵：403/404/409/413 × {浏览器式, `*/*`, `application/json`} | `CleanupBNegotiationAcceptanceTest#b04AcceptMatrix` | 通过 | 12 组：403（bob 读 alice）/404（删后详情）/409（翻 tag）/413（10 MB+1）；浏览器式 → HTML + 冻结文案，`*/*` 与 JSON → JSON `code/message`；413 HTML 走页面 `POST /files`，JSON 走 `/api/files` |
| B-05 | 401 矩阵：匿名页面/API，浏览器式 → 302，JSON → 401 | `CleanupBNegotiationAcceptanceTest#b05UnauthenticatedMatrix` | 通过 | 匿名 `/files`、`/api/files` 浏览器式 → 302 `/login` 且 body 空；`/api/files` 的 `*/*`/JSON → 401 `UNAUTHENTICATED`；登出后 API JSON → 401、浏览器式 → 302 |
| B-06 | 错误页无泄漏：`<script>`/路径/SQL/异常类名/超长 reason → 只渲染白名单句 | `CleanupBNegotiationAcceptanceTest#b06ErrorPageLeakFree` | 通过 | `/error` 注入 5 类恶意 reason + 20k 超长值；403 HTML 只含“拒绝访问”，无注入串、无 `SQLException`、无 `/srv/secret/`、无 `<script>`，body < 5000；401 HTML → 302 `/login` body 空 |
| B-07 | 页面/API 文案同源：`/files/{otherId}` 403 与 `/api` 403 同句 | `CleanupBNegotiationAcceptanceTest#b07PageAndApiShareTheSameMessages` | 通过（降级验证，见 §五.2） | 页面 403 取 `ResponseStatusException` 的 403/`FORBIDDEN_FILE`；同一 reason 经 `/error` 渲染出同一冻结句；API 403 JSON message 同句；删后 404 页面/API 同为“资源不存在” |
| B-08 | 范围守卫：关键文件 diff 为空（脚本形式） | `CleanupBNegotiationAcceptanceTest#b08ScopeGuard` | 通过 | classpath 基线 111 行 SHA-256：`src/main` 91、`db` 2、`docs/uml` 13、`pom.xml`、`10-spec`、`20-eval`、`00-intent`；逐文件哈希相等且 key 集合完全相等（新增/删除文件也会失败）；`tools/check-scope-p4-cleanup-b.sh` 另做 git 侧复核 |
| B-09 | 409 HTML 成对断言：篡改密文后浏览器式 → 409 HTML；API → 409 JSON | `CleanupBNegotiationAcceptanceTest#b09TamperedObjectHasBoth409Shapes` | 通过 | 同一篡改对象：浏览器式 → 409 text/html + “文件完整性校验失败”；API → 409 JSON `INTEGRITY_FAILURE`；审计 `INTEGRITY_FAILURE/FAILURE/TAMPERED` |
| B-10 | `uploadTooLarge` 纵深防御：一次请求只写一条 OVERSIZE | `CleanupBNegotiationAcceptanceTest#b10UploadTooLargeWritesExactlyOneAudit` | 通过 | 线程内设 `AuthenticatedUser` 后直接调 `pageController.uploadTooLarge(new RedirectAttributesModelMap())` → `redirect:/files`、flash=`PAYLOAD_TOO_LARGE`、audit=1；再 12 MB+1 raw 走 guard → 413，audit 总数=2（guard 1 + 直测 1，无同请求双写） |
| B-11 | 匿名超限：只断言“被拒绝且无对象”，不预设 401/302/413 | `CleanupBNegotiationAcceptanceTest#b11AnonymousOversizeIsRejectedWithoutObject` | 通过 | 匿名 12 MB+1 raw multipart：status 在 300…499；`objects` 与 `files` 行数均不变；不硬编码具体状态 |
| C-01 | 密文/DB nonce 绑定：对象前 12B = `files.nonce`；长度 = 明文 + 28 | `CleanupCCryptoAcceptanceTest#c01StoredNonceMatchesDatabase` | 通过 | 落盘长度 = 明文 + 28；前 12B 与 DB `nonce` 逐字节相等；对象中无 `%PDF-1.7`/marker 明文 |
| C-02 | 分位置篡改：nonce / 中段 / tag 各 1 字节 → 409 | `CleanupCCryptoAcceptanceTest#c02TamperingAtThreePositions` | 通过 | 偏移 0（nonce）→409 + `NONCE_MISMATCH`；中段→409 + `TAMPERED`；末字节（tag）→409 + `TAMPERED`；三例均无明文返回 |
| C-03 | 摘要/长度分支：改 `files.sha256` / `size_bytes` → 409 | `CleanupCCryptoAcceptanceTest#c03DigestAndLengthBranches` | 通过 | 改 sha256→409 `DIGEST_MISMATCH`，恢复后 200 且字节一致；size+1→409 `DIGEST_MISMATCH` |
| C-04 | 缺对象：删对象后下载 → 500 固定体、无路径 | `CleanupCCryptoAcceptanceTest#c04MissingObjectIsFixed500` | 通过 | 删对象→500 `INTERNAL_ERROR`/“服务器内部错误”；body 字段仅 `code`,`message`；无 storageKey/路径/异常类名；审计 `OBJECT_MISSING` |
| C-05 | 密钥矩阵：缺失/空白/非法 Base64/31B/33B → 启动失败，固定消息 1 次 | `CleanupCCryptoAcceptanceTest#c05MasterKeyMatrix` | 通过（反射直测，见 §五.1） | `MasterKeyProvider.parse(String)`：null/空白/`@@@not-base64@@@`/31B/33B → `IllegalStateException` 固定消息、`cause == null`；32B → `SecretKeySpec`(AES, 32B) 合法 |
| C-06 | 真实 10 MB 边界（RANDOM_PORT） | `CleanupCRealHttpAcceptanceTest#c06RealTenMegabyteBoundary` | 通过 | 真实 HTTP：10 MB 上传 201、下载 200 且字节一致；10 MB+1 → 413 JSON `PAYLOAD_TOO_LARGE`；objects=1；tmp 为空 |
| C-07 | 脱敏回归：上传/下载/篡改/缺对象日志与响应 0 命中 | `CleanupCCryptoAcceptanceTest#c07NoSensitiveMaterialInLogsOrErrorBodies` | 通过 | Logback root `ListAppender` 抓上传/下载/篡改/缺对象日志：3 个 storageKey、明文 marker、master key、DB 口令 0 命中；409/500 body 仅 `code`,`message`，无 `test-storage` |
| C-08 | nonce 唯一性 1000 次 | `CleanupCCryptoAcceptanceTest#c08NonceUniqueness1000` | 通过 | `cipher.encrypt` 1000 次，nonce 去重后仍 1000；每次 nonce 12B、总长 = 明文 + 28 |

---

## 五、明确未覆盖 / 降级验证（不得写成“已验证”）

1. **C-05 的真实进程启动失败路径未覆盖**：沙箱禁止测试内 fork 子 JVM（历史 `CreatePipe error=5`，`pom.xml` 已 `forkCount=0`），无法在 JUnit 中 `ProcessBuilder` 启动一个缺 key/坏 key 的 Spring Boot 进程。当前验证是**反射直测** `MasterKeyProvider.parse(String)` 的 5 类非法输入 + 32B 合法分支，证明固定消息、无 cause、32B 接受；**没有**证明“真实启动只打印固定消息 1 次、退出码 1、无密钥值”这一整链。该链此前在 P4-④ 施工侧用真实启动做过，但本卡未重跑。
2. **B-07 的真实浏览器页面渲染未覆盖**：MockMvc 不执行 `ResponseStatusException` 的 `/error` 二次 dispatch，页面 `GET /files/{id}` 的 body 在测试里为空。当前用 `getResolvedException()` 断言 403/`FORBIDDEN_FILE`，再以 `/error` + `ERROR_STATUS_CODE`/`ERROR_MESSAGE` 断言同一句渲染；**没有**在真实浏览器点击 `/files/{otherId}` 看页面。真实 Chrome 本机未安装，未做浏览器点击/Ui 断言。
3. **B-04 的 413 HTML 走页面表单，不是 `/api/files` 的 HTML**：`/api/files` 的 `produces=application/json`，`Accept: text/html` 会落到 API fallback 404；因此 413 HTML 用页面 `POST /files` 验证，413 JSON 用 `/api/files` 验证。这是测试路径选择，不是产品行为降级。
4. **C-07 的日志抓取范围**：只抓当前 JVM 的 root logger，未读取宿主机滚动日志文件；能证明应用代码不主动写敏感值，不能证明操作系统/容器层日志。
5. **B-08 是当前快照守卫**：基线是施工时生成的 111 行 SHA-256；它能发现“相对该快照的修改/新增/删除”，不替代 git 历史审计。复核仍应看 `git show --stat HEAD`。
6. **真实 Chrome/Edge/Firefox UI 未在本卡重跑**：本卡是 test-only，不重复 P4-⑦ 的浏览器验收；不声称“真机浏览器已验证”。

---

## 六、范围说明

### 6.1 新增文件（6 个）

| 文件 | 作用 |
|---|---|
| `src/test/java/com/sfs/acceptance/CleanupBTestSupport.java` | 新增支撑类：CSRF 抓取、审计查询、对象路径、线程 principal、raw multipart、DOCX/ZIP 样本、脱敏断言 |
| `src/test/java/com/sfs/acceptance/CleanupBNegotiationAcceptanceTest.java` | B-01…B-11 共 11 条 |
| `src/test/java/com/sfs/acceptance/CleanupCCryptoAcceptanceTest.java` | C-01…C-05、C-07、C-08 共 7 条 |
| `src/test/java/com/sfs/acceptance/CleanupCRealHttpAcceptanceTest.java` | C-06 真实 HTTP 1 条 |
| `src/test/resources/P4-cleanup-B-scope-baseline.txt` | B-08 的 111 行 SHA-256 基线 |
| `tools/check-scope-p4-cleanup-b.sh` | git 侧范围守卫（新增探测脚本） |

### 6.2 文档更新

- `docs/00-progress.md`：§0 当前状态、§1 P4-cleanup-B 行、§2 会话索引第 17 行；
- `docs/30-ai-log.md`：本卡施工/测试/收尾记录；
- `CHANGELOG.md`：`[Unreleased]` 追加本卡条目；
- 本表：`docs/reviews/P4-cleanup-B-审计表.md`（新建）。

### 6.3 明确未改

- `src/main/**`（含 `FileService`、`ContentTypeDetector`、`SecurityConfig`、`AppErrorController`、`PageController`、`UploadSizeGuardFilter`）；
- `db/**`、`pom.xml`、`docs/10-spec.md`、`docs/20-eval-cases.md`、`docs/00-intent.md`、`docs/uml/**`；
- 既有 60 条测试的任何断言、测试名、测试数据。

---

## 七、复核签字

| 项 | 内容 |
|---|---|
| 复核结论 | ☐ 通过　☐ 打回　☐ 证据不足 |
| 签字人 | |
| 日期 | |
| 备注 | |

### 7.1 复核窗口重点抽查建议

1. 先跑 `bash tools/check-scope-p4-cleanup-b.sh`，确认 `src/main=0`、`existing-tests=0`。
2. 跑全量，确认 79/0/0/0，且 `CleanupB*`/`CleanupC*` 计数为 11/7/1。
3. 抽查 B-04 的 12 组矩阵与 B-09 的 409 HTML/JSON 成对断言是否真的同对象、同请求。
4. 抽查 C-02 的 3 个偏移（0/中段/末字节）与 C-03 的两个分支（sha256/size_bytes）。
5. 对 §五 的 6 条未覆盖项确认“未覆盖 + 原因”写法，不接受“已验证”。
