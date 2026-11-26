# P4-⑦-fix 上传提示与错误页审计表（人工签字）

> **审计对象**：本次施工提交（`fix: P4-7-fix 上传提示与拒绝回显`，提交号见 `git log -1`）。
> **依据**：[10-spec](../10-spec.md) §0.2（10 MB = 10,485,760 字节）、§0.3、§3.2（统一错误体）、§6.7.2（8 类白名单 + 内容识别）、R-09/R-10；[00-progress](../00-progress.md) §1 P4-⑦-fix 行；[00-kickoff](../00-kickoff.md) §4.2 复核卡；[10-spec §1.2 I-10](../10-spec.md)（错误响应无堆栈/路径/SQL/密钥）；[`UploadHintAndErrorNegotiationAcceptanceTest`](../../src/test/java/com/sfs/acceptance/UploadHintAndErrorNegotiationAcceptanceTest.java)；[`PageAcceptanceTest`](../../src/test/java/com/sfs/acceptance/PageAcceptanceTest.java)（只读）。
> **为什么必须你签**：本卡改变的是“用户看到的提示”和“浏览器/程序两种客户端的响应形态”；提示是否与服务端判定一致、HTML 错误页是否泄漏异常文本、程序 JSON 是否保持原样，必须人工复核。AI 只做施工与技术自测，**不构成审批**。
> **日期**：2026-11-26
> **说明**：本表由施工窗口建壳并填入“施工侧自测”；**§二 逐项结论与 §五 签字栏由复核窗口填写**，施工侧不代签、不写“通过”。

**复核结论：通过（授权代录，2026-11-26）**；技术结论为建议通过；遗留 L1–L5（及施工包范围遗留 L6）已全部写入回执 `target/P4-7-fix-复核回执.txt`。

> **复核窗口记录（2026-11-26）**：§二 14 项与 §5.1 已由复核窗口填写；**§五 已按用户授权原话「签字，但是所有的遗留项要写到回执里」代录（2026-11-26）**。逐项证据、遗留与测试点见 [P4-7-fix-复核.md](P4-7-fix-复核.md)。

---

## 一、审计路线（按这个顺序）

在工程根目录打开 PowerShell：

```powershell
# 1) 上传区文案与 accept（R-10 原文；10 MB 注释指向 spec/配置）
Get-Content .\src\main\resources\templates\files.html

# 2) 页面拒绝回显与 pageError 保留 reason
Get-Content .\src\main\java\com\sfs\controller\PageController.java

# 3) 内容协商：REST 异常、Boot /error、未登录入口
Get-Content .\src\main\java\com\sfs\controller\GlobalExceptionHandler.java
Get-Content .\src\main\java\com\sfs\controller\AppErrorController.java
Get-Content .\src\main\java\com\sfs\security\JsonAuthenticationEntryPoint.java

# 4) 错误页样式（无第三方资源；错误页只链接 /css/app.css）
Get-Content .\src\main\resources\static\css\app.css

# 5) 新增测试；现有 49 条断言不应有 diff
Get-Content .\src\test\java\com\sfs\acceptance\UploadHintAndErrorNegotiationAcceptanceTest.java
git diff --stat -- src/test
```

静态检查（期望为 0 / 空）：

```powershell
# 白名单与权限判定必须 0 改动
git diff -- src/main/java/com/sfs/storage/ContentTypeDetector.java
git diff -- src/main/java/com/sfs/service/FileService.java
git diff -- src/main/java/com/sfs/config/SecurityConfig.java
git diff -- db pom.xml docs/10-spec.md docs/20-eval-cases.md

# 无 th:utext；错误页无异常类名/堆栈/路径拼接
Get-ChildItem .\src\main\resources\templates -Recurse -File | Select-String -Pattern 'th:utext'
Select-String -Path .\src\main\java\com\sfs\controller\AppErrorController.java -Pattern 'getStackTrace|exception\.getMessage|getRequestURI\(\).*\+'
```

---

## 二、验收判定（复核窗口逐项填 ☐ / ✅ / ❌ / ⚠️）

| # | 判定项 | 期望 | 结论 | 证据（复核窗口填写） |
|---|---|---|---|---|
| 1 | 上传前提示 | `/files` 上传区出现与 R-10 一字不差的文案；10 MB 文案处有注释指向 10-spec/配置 | ✅ | R-10 原文逐字命中；[`files.html:26-32`](../../src/main/resources/templates/files.html#L26-L32) 注释指向 10-spec/`application.yml`/`MAX_FILE_SIZE`；`live-evidence.txt` PASS “exact R-10 hint” |
| 2 | `accept` 属性 | 文件输入为 `accept=".pdf,.docx,.txt,.png,.jpg,.jpeg,.csv,.zip"`；服务端校验一条不少 | ✅ | 渲染 HTML 恰为该值（[`files.html:35`](../../src/main/resources/templates/files.html#L35)）；服务端 `ContentTypeDetector` 同样 8 个扩展名；8 类样本实测均 201（`eight-types.txt`） |
| 3 | 服务端判定未动 | `ContentTypeDetector` / `FileService` 权限判定 diff 为空；未放宽白名单 | ✅ | `git diff` 对 3 文件 + db/pom/10-spec/20-eval 为空；未放宽白名单（复核文档 §4、`supplemental-evidence.txt`） |
| 4 | 页面拒绝回显 | `POST /files` 捕获 `ApiException`（400/413）并用服务端 message 作为 flash；重定向回 `/files`，列表仍可用 | ✅ | `.exe`（400）→ 302 `/files` + “不支持的文件类型”；query-token 容器 413 → 302 + “文件超过 10 MB 限制”；列表仍可用。正常浏览器隐藏域 413 另有 CSRF 先手，见第 14 项 |
| 5 | `.exe` 拒绝 | 上传 `payload.exe` → 302 `/files`；随后页面含“不支持的文件类型”，列表标题/内容仍在 | ✅ | 浏览器式表单上传 `payload.exe` → 302；页面含“不支持的文件类型”与“我的文件”。证据：`live-evidence.txt` 连续 PASS |
| 6 | 403/404/409/413 协商 | `Accept` 含 `text/html` 的 API 错误 → HTML 错误页；`*/*`、`application/json` → JSON 原样 | ✅ | 403/404/413 的 HTML 与 JSON 均实测；409 与 403/404/413 共用 `isHtmlStatus`，HTML 409 未单独构造（复核文档 §6.4），JSON 409 由既有 `CryptoAcceptanceTest` 覆盖 |
| 7 | 401 协商 | 浏览器式未登录 API/页面 → 302 `/login`；程序式 → 401 JSON 不变 | ✅ | 匿名浏览器式 API → 302 `/login` 且 body 0 字节；`application/json` → 401 `UNAUTHENTICATED`；页面未登录同样 302。证据：`live-evidence.txt` |
| 8 | 错误页内容 | 只显示 `ApiError` 常量文案 + “返回文件列表”“返回登录”链接；无异常文本/路径/堆栈/SQL/版本；动态值 HTML 转义 | ✅ | 只显示状态码 + 冻结文案 + `/files`、`/login` 链接；`SAFE_MESSAGES` 白名单 + `HtmlUtils` 转义；实测无异常类/路径/栈/SQL。证据：`api403.html`、复核文档 §2 #8 |
| 9 | 页面级 reason | `PageController.pageError` 保留 `failure.error().message()`；`AppErrorController` 只接受 `ApiErrors` 白名单内的 reason，其他回退到状态默认文案 | ✅ | 越权 `/files/{otherId}` → 403 HTML“文件不存在或无权访问”；自己的已删除文件 → 404 HTML“资源不存在”；`/error` 非白名单 reason 回退默认文案。证据：`page403.html`、`api404b.html` |
| 10 | 新增测试 | 7 条新测试绿：文案、accept、.exe 回显、HTML 403、JSON 403、匿名 302、匿名 401 | ✅ | `.\tools\mvn.cmd -q -Dtest=UploadHintAndErrorNegotiationAcceptanceTest test` → 7/0/0/0；另覆盖 `/error` 文案/链接 |
| 11 | 回归 | 全量 **56 = 49 + 7 绿 / 0 error**；现有 49 条断言 0 改动 | ✅ | 等价命令 `source target/test-env.sh && ./tools/mvn.cmd -q test` → **56 tests / 0 failures / 0 errors / 0 skipped**；父提交 49 个 `@Test`，当前 56；`src/test` 只新增 1 个文件。证据：`target/review-p4-7-fix-test-summary.txt` |
| 12 | 改动面 | 只改 6 个允许文件 + 1 个新测试；未改 `db/**`、`pom.xml`、10-spec、20-eval、现有断言 | ✅ | `git diff --name-status` 只列允许文件；禁止文件 diff 为空。备注：`AppErrorController` 整文件 CRLF→LF，diff 膨胀但无功能差异（复核文档 §6.5） |
| 13 | 真实 HTTP | 浏览器式 403 HTML、程序式 403 JSON、匿名 302/401、`.exe` 回显、提示/accept 均实测通过（19 PASS） | ✅ | 本次独立复跑 **34 PASS / 0 FAIL / 1 NOTE**（施工侧 19 PASS 亦复现）：提示/accept、.exe、HTML 403 vs JSON 403、匿名 302/401、页面 403、10 MB/10 MB+1、413 页面分支。证据：`target/review-p4-7-fix-live/live-evidence.txt` |
| 14 | 遗留判定 | 见 §四.2：浏览器 multipart `_csrf` 隐藏域在 **10 MB+1** 时先被安全过滤器判 CSRF 403（本卡范围外，未改安全链）；QA 是否接受 | ⚠️ | 浏览器隐藏域 `_csrf` 的 **10 MB+1** 先被 CSRF 判 403 JSON（`拒绝访问`），未进入 MVC 413；施工包已披露，修复需改安全链（本卡禁止）。**是否接受需人工决定**；技术上建议单开 CR。详见复核文档 §6.1 |

---

## 三、施工侧自测（供复核引用）

### 3.1 自动测试

| 命令 | 结果 |
|---|---|
| `source target/test-env.sh && tools/mvn -q -Dtest=UploadHintAndErrorNegotiationAcceptanceTest test` | `Tests run: 7, Failures: 0, Errors: 0, Skipped: 0` |
| `source target/test-env.sh && tools/mvn -q test` | **56/56 绿 / 0 error**（49 原有 + 7 新增）；退出码 0 |

覆盖：页面含 R-10 原文与 8 类 `accept`；`.exe` 表单上传 → 302 + “不支持的文件类型”且列表仍渲染；`Accept: text/html` 下载他人文件 → 403 `text/html` + “文件不存在或无权访问” + 两个返回链接、无 JSON；`Accept: */*` → 403 `application/json` 固定体；匿名浏览器 → 302 `/login`；匿名程序 → 401 JSON；`/error` 页展示冻结文案 + 返回链接且不含 exception。

### 3.2 静态检查

| 命令 | 结果 |
|---|---|
| `git diff -- src/main/java/com/sfs/storage/ContentTypeDetector.java src/main/java/com/sfs/service/FileService.java src/main/java/com/sfs/config/SecurityConfig.java` | 空（0 改动） |
| `git diff -- db pom.xml docs/10-spec.md docs/20-eval-cases.md` | 空 |
| `git diff --stat -- src/test` | 仅新增 `UploadHintAndErrorNegotiationAcceptanceTest.java`（现有 49 条断言 0 改动） |
| `grep -rn "th:utext" src/main/resources/templates` | 0 处 |
| `git diff --check` | 无空白错误 |

### 3.3 真实 HTTP（18082，jar 由 `target/classes` 启动，脚本在 `target/p4-7-fix-live.sh`，证据 `target/p4-7-fix-live/live-evidence.txt`）

```text
RESULT: PASS=19 FAIL=0 NOTE=1
PASS  files page 200
PASS  exact R-10 hint
PASS  accept attribute
PASS  owner upload 201
PASS  browser 403 status 403 + content-type text/html + frozen message + return links + no JSON
PASS  program 403 status 403 + content-type application/json + frozen JSON
PASS  anonymous browser 302 /login
PASS  anonymous program 401 json
PASS  exe upload redirect 302 + rejection reason on page + list still usable
PASS  oversize redirect via page handler + oversize frozen reason on page
NOTE  browser hidden-field 10MB+1 hits CSRF before MVC (pre-existing security-filter order)
```

---

## 四、范围说明与遗留（请复核确认）

### 4.1 本期改动

| 文件 | 改动 | 说明 |
|---|---|---|
| `templates/files.html` | 上传提示、`accept`、`aria-describedby`、注释 | 文案逐字对齐 R-10；`accept` 只是选择器提示，服务端校验未动 |
| `static/css/app.css` | `.upload-hint`、`.error-page`、`.error-actions` | 仅样式；无第三方资源/脚本 |
| `controller/PageController.java` | `pageError` 保留 ApiError reason；容器级 413 回 `/files` + 固定文案 | 不改变 JSON 通道；列表可继续使用 |
| `controller/AppErrorController.java` | HTML 错误页（状态 + 冻结文案 + 两个链接）；`text/html` 优先于 `/api` 的 JSON 判定；401 重定向 | 文案白名单 `ApiErrors`；`HtmlUtils` 转义 |
| `controller/GlobalExceptionHandler.java` | `ApiException` 与容器 413 按 `Accept` 协商；401 HTML → 302 | 403/404/409/413 走 HTML；其余 JSON 字节不变 |
| `security/JsonAuthenticationEntryPoint.java` | `Accept` 含 `text/html` 的未登录请求 → 302 `/login` | 程序式 API 仍 401 JSON |
| `src/test/**` | 新增 7 条验收测试 | 现有断言 0 改动 |

### 4.2 遗留（不在本卡允许清单内）

1. **浏览器 multipart 10 MB+1 先被 CSRF 拦截**：上传表单把 `_csrf` 放在 multipart 字段里，`CsrfFilter` 读取该参数时会先触发 multipart 解析；超过容器 `max-file-size: 10MB` 的 part 解析失败，请求在进入 MVC 前被判 CSRF 403（`JsonAccessDeniedHandler` 返回 JSON）。本卡允许清单不含 `SecurityConfig` / `JsonAccessDeniedHandler` / `application.yml`，因此未改；已用“同一 token 走 query”的测试客户端证明 `PageController` 的 413 分支会回 `/files` 并显示“文件超过 10 MB 限制”。若要求浏览器直接看到该文案，建议单开 CR（调整 CSRF token 位置或过滤器顺序），**不要在本卡顺手改安全链**。
2. 本卡未放宽白名单；`ContentTypeDetector` / `FileService` / `SecurityConfig` 0 改动。

---

## 五、复核签字（人工）

| 项 | 内容 |
|---|---|
| 复核结论 | ☑ 通过　☐ 打回　☐ 证据不足 |
| 签字人 | Daybreak（授权代录） |
| 日期 | 2026-11-26 |
| 授权原话 | 签字，但是所有的遗留项要写到回执里 |
| 回执路径 | `target/P4-7-fix-复核回执.txt` |

> 本回执已按用户要求把 **L1–L5 及施工包范围遗留 L6** 全部列入“遗留”，未遗漏；L7 为证据来源说明。

### 5.1 【增加可靠的测试点】（复核窗口填，≤8 条）

1. **单源一致性**：解析 `files.html` 提示/`accept`、`ContentTypeDetector` 扩展名、`FileService.MAX_FILE_SIZE`、`application.yml` 的 `max-file-size`，断言四者逐项相等；8 类样本各 201、`.exe` 400。
2. **10 MB 边界 + 真实表单形状**：10,485,760 字节 → 201；+1 → 413（API JSON 精确 body）；再以隐藏域 `_csrf` 提交超限 multipart，锁定当前 CSRF 403/JSON 行为，L1 修复后改断言 413 页面。
3. **页面 413 可达性**：header/query 携带 CSRF token 提交超限文件，断言 302 `/files`、flash“文件超过 10 MB 限制”、列表 200；并断言 `FILE_UPLOAD/DENIED/OVERSIZE` 审计（L2 决定后落地）。
4. **Accept 矩阵**：403/404/409/413 × {浏览器式 `Accept`（含 `*/*`）、`Accept: */*`、`application/json`}；HTML 断言 `text/html` + 冻结文案 + 两链接 + 无 JSON，JSON 断言状态/头/code/message 逐字节；409 用篡改密文构造。
5. **401 矩阵**：匿名页面/API + 浏览器式 `Accept` → 302 `/login` 且 body 空；匿名 API + JSON → 401 `UNAUTHENTICATED`；登录后会话过期/被禁用后的下一次请求同样区分 302/401。
6. **错误页无泄漏**：向 `/error` 注入 `<script>`、路径、SQL、异常类名、超长 reason；断言只渲染 `SAFE_MESSAGES` 句子、HTML 转义、无堆栈/路径/SQL/版本；401 HTML → 302。
7. **页面/API 文案同源**：`/files/{otherId}` 403、自己的已删除文件 404，与对应 `/api` 的 403/404 断言同一句冻结文案。
8. **范围守卫**：CI/脚本断言 `ContentTypeDetector`/`FileService`/`SecurityConfig`/`db`/`pom.xml`/10-spec/20-eval diff 为空；现有 49 条测试文件零改动；新增 `@Test` 只出现在新文件或经批准文件。
