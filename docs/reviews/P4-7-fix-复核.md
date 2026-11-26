# P4-⑦-fix 上传提示与错误页复核文档

> **复核对象**：commit `a1041a8`（`fix: P4-7-fix 上传提示与拒绝回显`）。
> **审计表**：[P4-7-fix-审计表.md](P4-7-fix-审计表.md)。
> **复核方式**：静态走查 + 全量 Maven 测试（真实 MySQL）+ 独立启动应用（`127.0.0.1:18083`）的 HTTP 矩阵（浏览器式 `Accept` / `*/*` / `application/json`）+ 8 类白名单样本实测 + 10 MB 边界实测 + 服务端渲染 HTML 检查。
> **约束**：复核期间未修改 `src/main`、`src/test`；只用临时账号与临时文件；应用和测试进程在复核结束后已停止。
> **日期**：2026-11-26。
> **复核窗口**：AI 复核窗口（技术复核；签字按用户 2026-11-26 原话「签字，但是所有的遗留项要写到回执里」代录，见 §8）。

**技术结论：建议通过（附条件与遗留；已按用户授权代录签字，见 §8）。**

**阻断项：本卡验收范围内无。** 用户已于 2026-11-26 确认签字并要求把所有遗留写入回执；L1（浏览器 `10 MB + 1` 先被判 CSRF 403）已作为范围外遗留列入回执，技术上建议单开 CR，不在本卡改安全链。

---

## 1. 结论摘要

| 项 | 结果 |
|---|---|
| 上传前提示（R-10 原文） | ✅ `/files` 渲染后含“支持 PDF / DOCX / TXT / PNG / JPG / JPEG / CSV / ZIP；单文件 ≤ 10 MB” |
| `accept` 属性 | ✅ `accept=".pdf,.docx,.txt,.png,.jpg,.jpeg,.csv,.zip"`，8 个扩展名与服务端一致 |
| 提示与校验一致 | ✅ 页面 8 类 + 10 MB 与 `ContentTypeDetector` / `FileService.MAX_FILE_SIZE` / `application.yml` 完全一致；8 类样本均 201；10 MB 整 201、+1 字节 413 |
| 白名单未放宽 | ✅ `ContentTypeDetector` / `FileService` / `SecurityConfig` / `db` / `pom.xml` / 10-spec / 20-eval diff 均为空 |
| `.exe` 拒绝回显 | ✅ 浏览器式表单上传 → 302 `/files`，页面含“不支持的文件类型”，列表仍可用 |
| 403/404/413 协商 | ✅ 浏览器式 `Accept` → HTML 错误页；`*/*` / JSON → JSON 原样；404、413 均实测 |
| 409 协商 | ✅（代码走查）409 与 403/404/413 同一分支；JSON 409 由既有 `CryptoAcceptanceTest` 覆盖，HTML 409 未单独构造（见 §6 L4） |
| 401 协商 | ✅ 浏览器式未登录 → 302 `/login`（空 body）；程序式 → 401 JSON（`UNAUTHENTICATED`） |
| 错误页内容 | ✅ 只显示状态码 + 冻结文案 + `/files`、`/login` 链接；无异常类/堆栈/路径/SQL；动态值白名单 + `HtmlUtils` 转义 |
| 新增测试 | ✅ `UploadHintAndErrorNegotiationAcceptanceTest` 7/7 绿 |
| 全量回归 | ✅ 实测 **56 / 0 / 0 / 0**（49 原有 + 7 新增）；父提交 49 个 `@Test`，当前 56 个；`src/test` 只新增 1 个文件 |
| 改动面 | ✅ 只改 6 个允许文件 + 1 个新测试 + 台账/日志/CHANGELOG/审计表；未改禁止文件 |
| 真实 HTTP | ✅ 本次独立复跑 **34 PASS / 0 FAIL / 1 NOTE**（施工侧 19 PASS 亦复现） |
| 浏览器 `10 MB + 1` | ⚠️ 正常浏览器表单先被 CSRF 判 403 JSON（`拒绝访问`），不是 413 页面；施工包已披露，属范围外遗留 |
| 真实浏览器可视化 | ⚠️ 本机 Edge headless 在沙箱下无法启动（`Access denied`）；本次以浏览器等价 `Accept` + 渲染后 HTML 验证，未做可视化点击（见 §6 L3） |

---

## 2. 逐项判定（对应审计表 §二 14 项）

| # | 判定项 | 结论 | 证据 |
|---|---|---|---|
| 1 | 上传前提示 | ✅ | [`files.html:32`](../../src/main/resources/templates/files.html#L32) 为 R-10 原文；[`files.html:26-31`](../../src/main/resources/templates/files.html#L26-L31) 注释指向 10-spec / `application.yml` / `FileService.MAX_FILE_SIZE`；独立启动应用后 `GET /files` 200，原文逐字命中（`target/review-p4-7-fix-live/live-evidence.txt` 第 4 行） |
| 2 | `accept` 属性 | ✅ | [`files.html:34-36`](../../src/main/resources/templates/files.html#L34-L36)；渲染 HTML 含 `accept=".pdf,.docx,.txt,.png,.jpg,.jpeg,.csv,.zip"`；服务端 [`ContentTypeDetector.java:43-52`](../../src/main/java/com/sfs/storage/ContentTypeDetector.java#L43-L52) 恰为这 8 个扩展名；8 类样本实测均 201（`eight-types.txt`） |
| 3 | 服务端判定未动 | ✅ | `git diff a1041a8^ a1041a8 -- src/main/java/com/sfs/storage/ContentTypeDetector.java src/main/java/com/sfs/service/FileService.java src/main/java/com/sfs/config/SecurityConfig.java db pom.xml docs/10-spec.md docs/20-eval-cases.md` 输出为空；`git diff --name-status` 只列允许文件；父/当前 `@Test` 计数 49 → 56 |
| 4 | 页面拒绝回显 | ✅ | [`PageController.java:191-206`](../../src/main/java/com/sfs/controller/PageController.java#L191-L206) 捕获 `ApiException` 后写 `flashError` 并 302 `/files`；[`PageController.java:476-480`](../../src/main/java/com/sfs/controller/PageController.java#L476-L480) 容器 413 回 `/files` + 固定文案；`.exe` 与 query-token 413 均实测 302 + 文案 + 列表可用 |
| 5 | `.exe` 拒绝 | ✅ | 浏览器式 `multipart/form-data`（隐藏 `_csrf`）上传 `payload.exe` → 302 `/files`；随后页面含“不支持的文件类型”和“我的文件”（`live-evidence.txt` PASS 行） |
| 6 | 403/404/409/413 协商 | ✅ | [`GlobalExceptionHandler.java:45-56`](../../src/main/java/com/sfs/controller/GlobalExceptionHandler.java#L45-L56)、[`GlobalExceptionHandler.java:80-89`](../../src/main/java/com/sfs/controller/GlobalExceptionHandler.java#L80-L89)、[`GlobalExceptionHandler.java:102-104`](../../src/main/java/com/sfs/controller/GlobalExceptionHandler.java#L102-L104)；403/404/413 的 HTML 与 JSON 均实测；409 与 403/404/413 共用 `isHtmlStatus`，HTML 409 未单独构造（见 L4） |
| 7 | 401 协商 | ✅ | [`JsonAuthenticationEntryPoint.java:34-48`](../../src/main/java/com/sfs/security/JsonAuthenticationEntryPoint.java#L34-L48)；匿名浏览器 `Accept` 含 `text/html` → 302 `/login`、body 0 字节；`application/json` → 401 `UNAUTHENTICATED`；`GlobalExceptionHandler` 的 401 分支同样 302 |
| 8 | 错误页内容 | ✅ | [`AppErrorController.java:82-107`](../../src/main/java/com/sfs/controller/AppErrorController.java#L82-L107) 只输出状态码、冻结文案、两个链接；[`AppErrorController.java:44-54`](../../src/main/java/com/sfs/controller/AppErrorController.java#L44-L54) 文案白名单；[`AppErrorController.java:153-159`](../../src/main/java/com/sfs/controller/AppErrorController.java#L153-L159) 非白名单 reason 回退状态默认；[`AppErrorController.java:84`](../../src/main/java/com/sfs/controller/AppErrorController.java#L84) `HtmlUtils` 转义；实测 HTML 403/404/413 无 `exception`/`java.`/绝对路径/SQL（`live-evidence.txt` PASS “no exception/path/SQL leak”） |
| 9 | 页面级 reason | ✅ | [`PageController.java:443-452`](../../src/main/java/com/sfs/controller/PageController.java#L443-L452) 保留 `failure.error().message()`；实测越权 `/files/{otherId}` → 403 HTML“文件不存在或无权访问”；自己的已删除文件 → 404 HTML“资源不存在”；`/error` 只接受 `SAFE_MESSAGES` |
| 10 | 新增测试 | ✅ | `.\tools\mvn.cmd -q -Dtest=UploadHintAndErrorNegotiationAcceptanceTest test` → `Tests run: 7, Failures: 0, Errors: 0, Skipped: 0`；测试覆盖文案、`accept`、`.exe` 回显、HTML 403、JSON 403、匿名 302、匿名 401、`/error` 文案/链接 |
| 11 | 回归 | ✅ | 等价全量命令 `source target/test-env.sh && ./tools/mvn.cmd -q test` → **56/56 绿 / 0 error / 0 skipped**（见 `target/review-p4-7-fix-test-summary.txt`）；父提交 49 个 `@Test`，当前 56；`git diff a1041a8^ a1041a8 -- src/test` 只有新增测试文件 |
| 12 | 改动面 | ✅ | `git diff --name-status`：`files.html`、`app.css`、`PageController`、`AppErrorController`、`GlobalExceptionHandler`、`JsonAuthenticationEntryPoint`、新增测试，加允许的台账/日志/CHANGELOG/审计表；禁止文件 diff 为空。备注：`AppErrorController` 由 CRLF 全量改为 LF，diff 从 61 行膨胀到 221 行，属可读性噪声（见 L5） |
| 13 | 真实 HTTP | ✅ | 独立脚本 `target/review-p4-7-fix-live.sh` → **34 PASS / 0 FAIL / 1 NOTE**（`target/review-p4-7-fix-live/live-evidence.txt`）；覆盖提示、`accept`、`.exe`、HTML 403、JSON 403、匿名 302/401、页面 403、10 MB/10 MB+1、413 页面分支 |
| 14 | 遗留判定 | ⚠️ | 浏览器把 `_csrf` 放 multipart 隐藏域时，`10 MB + 1` 的 part 解析失败先被 CSRF 判 **403 JSON**（`{"code":"FORBIDDEN","message":"拒绝访问"}`），未进入 MVC 的 413 分支；施工包已披露，修复需改 `SecurityConfig` / CSRF token 位置 / 过滤器顺序，超出本卡允许清单。是否接受为遗留需人工决定（见 L1） |

---

## 3. 专项：提示与校验一致

### 3.1 单源核对

| 页面/配置 | 值 | 位置 |
|---|---|---|
| 页面提示 | `支持 PDF / DOCX / TXT / PNG / JPG / JPEG / CSV / ZIP；单文件 ≤ 10 MB` | [`files.html:32`](../../src/main/resources/templates/files.html#L32) |
| `accept` | `.pdf,.docx,.txt,.png,.jpg,.jpeg,.csv,.zip` | [`files.html:35`](../../src/main/resources/templates/files.html#L35) |
| 服务端扩展名 | `pdf`、`png`、`jpg`/`jpeg`、`docx`、`zip`、`txt`、`csv` | [`ContentTypeDetector.java:43-52`](../../src/main/java/com/sfs/storage/ContentTypeDetector.java#L43-L52) |
| 服务端大小上限 | `10L * 1024 * 1024 = 10,485,760`；`content.length > MAX_FILE_SIZE` 拒绝 | [`FileService.java:45`](../../src/main/java/com/sfs/service/FileService.java#L45)、[`FileService.java:111-113`](../../src/main/java/com/sfs/service/FileService.java#L111-L113) |
| 容器上限 | `max-file-size: 10MB`（= 10,485,760 字节） | [`application.yml:56-60`](../../src/main/resources/application.yml#L56-L60) |

### 3.2 实测

- **8 类全通过**：对运行中的应用逐个上传 `s.pdf`、`s.png`、`s.jpg`、`s.jpeg`、`s.docx`、`s.zip`、`s.txt`、`s.csv`，均返回 201，MIME 分别为 `application/pdf`、`image/png`、`image/jpeg`、`image/jpeg`、`application/vnd.openxmlformats-officedocument.wordprocessingml.document`、`application/zip`、`text/plain`、`text/csv`（`target/review-p4-7-fix-live/eight-types.txt`）。
- **10 MB 边界**：恰好 `10,485,760` 字节的 `ten.txt` → 201；`10,485,761` 字节的 `tenplus.txt` → 413 `{"code":"PAYLOAD_TOO_LARGE","message":"文件超过 10 MB 限制"}`（`live-evidence.txt` PASS 行、`target/review-p4-7-fix-live/ten-plus-one.json`）。
- **非白名单**：`.exe` → 400“不支持的文件类型”，不落对象；页面回显该服务端文案。

**结论：✅ 页面提示与客户端 `accept`、服务端扩展名、服务端与容器大小上限逐项一致；本次未发现“改一边忘另一边”的漂移。** 唯一的 UX 偏差是浏览器 `10 MB + 1` 的拒绝原因先被 CSRF 截获（L1），不是阈值不一致。

---

## 4. 专项：没有放宽白名单

```text
git diff a1041a8^ a1041a8 -- src/main/java/com/sfs/storage/ContentTypeDetector.java \
  src/main/java/com/sfs/service/FileService.java src/main/java/com/sfs/config/SecurityConfig.java \
  db pom.xml docs/10-spec.md docs/20-eval-cases.md
→ （空）
```

- `ContentTypeDetector` 仍只识别 8 个扩展名；`FileService` 仍只在 `detect` 之后按 10 MB 判定；`SecurityConfig` 未改。
- 8 类样本 201，`.exe` 400；未出现新增扩展名或放宽魔数/UTF-8/ZIP 校验。
- 现有 49 条断言未改：父提交 49 个 `@Test`，当前 56 个，唯一新增文件是 `UploadHintAndErrorNegotiationAcceptanceTest.java`。

**结论：✅ 未放宽白名单。**

---

## 5. 专项：两种客户端都能用

| 场景 | 客户端形态 | 实测结果 | 证据 |
|---|---|---|---|
| 他人文件下载 | 浏览器式 `Accept: text/html,...,*/*` | 403 `text/html`，含“文件不存在或无权访问”+ `/files`、`/login` 链接，无 JSON | `live-evidence.txt`；`api403.html` |
| 他人文件下载 | `Accept: */*` | 403 `application/json`，body 恰为 `{"code":"FORBIDDEN","message":"文件不存在或无权访问"}` | `api403.json` |
| 自己的已删除文件详情 | 浏览器式 `Accept` | 404 `text/html`，“资源不存在” | `api404b.html` / `api404b.headers` |
| 同一 404 | `Accept: */*` | 404 `application/json`，`{"code":"NOT_FOUND","message":"资源不存在"}` | `api404b.json` |
| 上传 `10 MB + 1`（API） | 浏览器式 `Accept` | 413 `text/html`，“文件超过 10 MB 限制” | `api413b.html` / `api413b.headers` |
| 上传 `10 MB + 1`（API） | `Accept: */*` | 413 `application/json`，`PAYLOAD_TOO_LARGE` / “文件超过 10 MB 限制” | `ten-plus-one.json` |
| 未登录 API | 浏览器式 `Accept` | 302 `/login`，body 0 字节 | `anon-browser.headers` / `live-evidence.txt` |
| 未登录 API | `application/json` | 401 `application/json`，`UNAUTHENTICATED` | `anon-json.json` |
| 页面越权详情 | 浏览器式 `Accept` | 403 `text/html`，“文件不存在或无权访问” | `page403.html` |
| 页面表单 `.exe` | 浏览器式表单（隐藏 `_csrf`） | 302 `/files`，“不支持的文件类型”，列表仍可用 | `live-evidence.txt` |
| 页面表单 `10 MB + 1` | 浏览器式表单（隐藏 `_csrf`） | ⚠️ 403 `application/json`，`FORBIDDEN` / “拒绝访问”（CSRF 先手，见 L1） | `live-evidence.txt` NOTE |

**结论：✅ 本卡要求的 403/404/413 HTML vs JSON、401 浏览器 302 vs 程序 JSON、`.exe` 页面回显均成立；⚠️ 页面表单 `10 MB + 1` 仍返回 JSON 403，属已披露的范围外遗留。**

---

## 6. 发现与遗留（请人工确认是否接受）

### 6.1 L1（⚠️ 需决策/另开 CR）浏览器 `10 MB + 1` 被 CSRF 先手

- **现象**：浏览器表单把 `_csrf` 放 multipart 隐藏域。`CsrfFilter` 调 `request.getParameter("_csrf")` 触发 multipart 解析；超过容器 `max-file-size` 的 part 解析失败，参数为空 → CSRF 判 403，`JsonAccessDeniedHandler` 返回 JSON `{"code":"FORBIDDEN","message":"拒绝访问"}`，请求未进入 MVC。
- **实测**：`live-evidence.txt` 的 NOTE；状态 403、body 如上；`PageController.uploadTooLarge` 只有把 token 放 query/header 的测试客户端才能触发（302 + “文件超过 10 MB 限制”）。
- **判定**：不是本卡引入的回归（改动前同样先经 CSRF），但本卡目标②“被拒时页面说清原因”在这条最常见的超限路径上没有达成；修复需要改安全链（本卡禁止改 `SecurityConfig`/`JsonAccessDeniedHandler`/`application.yml`）。**建议单开 CR，P5 前处理或明确接受；不要把本卡当安全链改动。**

### 6.2 L2（⚠️ 观察项）页面级 413 未写 `OVERSIZE` 审计

- `GlobalExceptionHandler.handleUploadTooLarge` 会写 `FILE_UPLOAD / DENIED / OVERSIZE`；[`PageController.uploadTooLarge`](../../src/main/java/com/sfs/controller/PageController.java#L476-L480) 只回显文案，未写审计。
- 正常浏览器路径上，CSRF 先手会写 CSRF 拒绝审计，reason 不是 `OVERSIZE`；query/header token 的页面 413 路径则没有 `OVERSIZE` 审计。
- 10-spec §5.1 的 `FILE_UPLOAD` 行允许 `OVERSIZE` reason。该项不在本卡验收段，建议在 L1 的 CR 里一并决定审计归属，避免同一“超限”在两个入口留下不同审计。

### 6.3 L3（⚠️ 证据限制）未做真实浏览器可视化点击

- 本机 Edge headless 在当前 DSH 沙箱下启动即 `ERROR: Access denied`（profile / network sandbox），未能完成可视化点击；Firefox 未在本轮启用。
- 本次用浏览器等价 `Accept` 头 + 服务端渲染 HTML 验证了提示、`accept`、`.exe` 表单提交、HTML/JSON 协商与 401 302。`accept` 是静态属性，服务端行为已覆盖；但“文件选择对话框默认只显示 8 类”属 OS 级 UI，未截图。建议签字前由人工在真实浏览器点一次 `/files` 和 `.exe`，或接受本项为 HTTP 级证据。

### 6.4 L4（⚠️ 测试缺口）409 HTML 未单独构造

- 403/404/413 的 HTML 与 JSON 已实测；409 与它们共用 `isHtmlStatus`，但本次未篡改密文构造 409 HTML。既有的 `CryptoAcceptanceTest` 覆盖 409 JSON。
- 建议在 §7 的 Accept 矩阵里用“上传后篡改对象字节”补 409 HTML/JSON 成对断言。

### 6.5 L5（ℹ️ 可读性）`AppErrorController` 整文件换行符变化

- 旧文件 61 行全 CRLF，新文件 160 行全 LF；`git diff` 因此从 61 行膨胀到 221 行，功能差异需用 `git diff --ignore-space-at-eol` 才清晰（功能差异 123 行）。
- 不影响行为，但增加复核成本；建议后续改动保持原文件换行符。

---

## 7. 【增加可靠的测试点】（≤8 条）

1. **单源一致性测试**：解析 `files.html` 的提示与 `accept`、`ContentTypeDetector` 的扩展名集合、`FileService.MAX_FILE_SIZE`、`application.yml` 的 `max-file-size`，断言四者逐项相等；再对 8 类样本各上传一次断言 201，`.exe` 断言 400。任何一侧单独改动都应让该测试变红。
2. **10 MB 边界 + 真实表单形状**：`10,485,760` 字节 → 201；`10,485,761` → 413（API JSON 精确 body）。另加一条以“隐藏域 `_csrf`”形状提交超限 multipart 的回归，锁定当前 CSRF 403/JSON 行为；L1 修复后改为断言 413 页面。
3. **页面 413 分支可达性**：用 header/query 形式携带 CSRF token 提交超限文件，断言 302 `/files`、flash“文件超过 10 MB 限制”、列表仍 200；同时断言 `FILE_UPLOAD/DENIED/OVERSIZE` 审计（L2 决定后落地）。
4. **Accept 矩阵**：403/404/409/413 × {浏览器式 `Accept`（含 `*/*`）、`Accept: */*`、`application/json`}；HTML 断言 `text/html`、冻结文案、两个链接、无 JSON；JSON 断言状态、`Content-Type`、`code`/`message` 逐字节；409 用篡改密文构造。
5. **401 矩阵**：匿名页面/API + 浏览器式 `Accept` → 302 `/login` 且 body 空；匿名 API + JSON → 401 `UNAUTHENTICATED`；登录后会话过期/被禁用后的下一次请求同样区分 302/401。
6. **错误页无泄漏**：向 `/error` 注入 `<script>`、路径、SQL、异常类名、超长 reason；断言只渲染 `SAFE_MESSAGES` 中句子、HTML 转义、无堆栈/路径/SQL/版本；再断言 401 HTML → 302。
7. **页面/API 文案同源**：`/files/{otherId}` 403、自己的已删除文件 404，与对应 `/api` 的 403/404 断言同一句冻结文案；防止页面和 API 各改一边。
8. **范围守卫**：CI/脚本断言 `ContentTypeDetector`、`FileService`、`SecurityConfig`、`db`、`pom.xml`、10-spec、20-eval 的 diff 为空；现有 49 条的测试文件零改动；新增 `@Test` 只能出现在新文件或经批准的文件中。

---

## 8. 复核签字（授权代录）

| 项 | 内容 |
|---|---|
| 复核结论 | ☑ 通过　☐ 打回　☐ 证据不足 |
| 签字人 | Daybreak（授权代录） |
| 日期 | 2026-11-26 |
| 授权原话 | 签字，但是所有的遗留项要写到回执里 |
| 回执路径 | `target/P4-7-fix-复核回执.txt`（已生成） |

> 本栏按用户 2026-11-26 原话授权代录，原话逐字引用；技术复核由 AI 完成，签字归属用户。**所有遗留项（L1–L5 及施工包范围遗留 L6）已按用户要求写入回执**，未遗漏。

---

## 9. 证据清单

| 证据 | 路径 |
|---|---|
| 被复核 commit | `a1041a8`（`git log -1`） |
| 全量测试（本次复核） | `target/review-p4-7-fix-full-test.log`、`target/review-p4-7-fix-test-summary.txt`（56/0/0/0） |
| 新增测试（本次复核） | `target/review-p4-7-fix-targeted-test.log`、`target/surefire-reports/com.sfs.acceptance.UploadHintAndErrorNegotiationAcceptanceTest.txt`（7/0/0/0） |
| 独立 HTTP 矩阵 | `target/review-p4-7-fix-live/live-evidence.txt`（34 PASS / 0 FAIL / 1 NOTE）、`target/review-p4-7-fix-live/supplemental-evidence.txt` |
| 8 类样本 | `target/review-p4-7-fix-live/eight-types.txt` |
| HTML/JSON 响应样本 | `target/review-p4-7-fix-live/api403.html`、`api404b.html`、`api404b.json`、`api413b.html`、`page403.html`、`ten-plus-one.json` |
| 应用日志 | `target/review-p4-7-fix-app.log` |
| 施工侧证据（复核引用） | `target/P4-7-fix-复核包.txt`、`target/P4-7-fix-测试汇总.txt`、`target/p4-7-fix-full-test.log`、`target/p4-7-fix-live/live-evidence.txt` |
| 复核包格式校验 | `.\tools\check-handoff.ps1 -Path .\target\P4-7-fix-复核包.txt` → `PASS: packet validated` |
| 审计表 | [P4-7-fix-审计表.md](P4-7-fix-审计表.md)（§五 已按授权代录签字；授权原话见上表） |
| 复核回执 | `target/P4-7-fix-复核回执.txt`（已按用户原话生成；全部遗留 L1–L6 已写入） |
