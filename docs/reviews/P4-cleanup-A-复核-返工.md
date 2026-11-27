# P4-cleanup-A 返工复核（浏览器超限 413 与审计）

| 项目 | 内容 |
|---|---|
| 卡号 | `P4-cleanup-A` |
| 复核对象 | 返工 commit `d8a0515`（`fix: P4-cleanup-A 浏览器超限 413 与审计`） |
| 上一轮结论 | [`docs/reviews/P4-cleanup-A-复核.md`](P4-cleanup-A-复核.md)：建议打回（窄范围返工），F1 阻断；本文档不改写该文件 |
| 审计表 | [`docs/reviews/P4-cleanup-A-审计表.md`](P4-cleanup-A-审计表.md)；§二 14 项、§5.1 与 §五已按授权填写并代录签字 |
| 复核日期 | 2026-11-27（Asia/Shanghai） |
| 复核执行 | AI 复核（lead）；签字按用户原话授权代录，归属用户 |
| 文档状态 | 复核意见（已签字通过，授权代录；非阻断项已处置，见 §6.2；回执已生成） |

> 本文档是复核意见，并记录 2026-11-27 按用户原话“签字 过”授权代录的签字；签字归属用户，AI 仅代录。回执见 `target/P4-cleanup-A-复核回执.txt`，授权原话逐字引用。
>
> 2026-11-27 复核后修正：已处理 §6.2 中可执行的文档/测试/注释/工具项；产品运行时代码未改；全量仍 `60/0/0/0`，定向 `4/0/0/0`。

## 1. 技术结论

**建议通过；2026-11-27 已按用户原话“签字 过”授权代录签字（签字归属用户，见 §10）。**

理由：

- F1 已闭环：`12,582,913 B` + 浏览器 `Accept` + 隐藏域 `_csrf` → `413 text/html`，无 `FORBIDDEN` JSON，恰好一条 `FILE_UPLOAD/FILE/DENIED/OVERSIZE`，无对象落盘；同请求改用 `X-CSRF-TOKEN` header 的行为一致。
- CSRF 未被削弱：令牌仓库、header/参数名、开关、授权规则均未改；已登录但无 `_csrf` 的 `10 MB + 1` 页面仍 `403 JSON`；同条件下 `12 MB+1` 得到 `413`，是 guard 在 CSRF 之前“只拒绝、不解析、不改状态”，不是放宽校验。
- 业务上限仍是 `10 MB`：`FileService.MAX_FILE_SIZE` 与 `content.length > MAX_FILE_SIZE` 分支 0 diff；`10 MB + 1` 页面仍 413 HTML，API 仍 413 JSON 精确体。
- L5 确实只是换行符：`AppErrorController` 在 `815f989..06adcf5` 的 raw diff 为 160 insertions/160 deletions，CR 计数 `0→160→160`；`git diff --ignore-space-at-eol` 为空；`d8a0515` 对该文件 0 diff。
- 无死区：guard 阈值 `12 MB` = 容器 `max-file-size`；`12,582,913 B` 由 guard 拦截；`10 MB+1` 且总长不超过 12 MB 的请求由容器解析后 `FileService` 拦截；chunked 无 `Content-Length` 同样 413。两条路径都得到 413 + OVERSIZE，不再出现 CSRF 403 的空档。
- 自动测试与真实容器均通过：全量 `60/0/0/0`，定向 `4/0/0/0`，施工脚本复跑 `PASS=24 FAIL=0`，独立 F1 探针 `PASS=22 FAIL=0`。

非阻断问题处置（详见 §6.2）：

1. 卡面“必跑命令”写 59 绿，实际与审计表/CR-003/施工包均为 60；属卡面计数过期，不是代码失败。卡面不在仓库内，已在 §6.2 L1 记录，建议人工更正为 60。
2. CR-003 两处 L5 措辞、两处“无 token 仍 403”边界已更正；审计表第 9/14 项已限定。
3. MockMvc 的 `12 MB + 1` 用例已去掉 `.with(csrf())`；阈值若回退到 >12 MB，请求会先到 CSRF 并以 403 JSON 失败，用例对阈值敏感。
4. `uploadTooLarge` 直测转 P4-cleanup-B（测试补强）；本卡不新增，以保持 d8a0515 的 60 条基线。
5. `files.html` 注释、`check_handoff.py` 卡号正则、`00-progress.md:16` 台账状态已修正；MockMvc 容器上限、真实浏览器点击、10–12 MB 临时落盘作为已披露的接受项保留。

上述处置不改变产品运行时代码；当前全量仍 `60/0/0/0`，定向 `4/0/0/0`。

## 2. 结论摘要

| 复核面 | 结论 | 关键证据 |
|---|---|---|
| F1 浏览器 12 MB+1 | ✅ 闭环 | 隐藏域与 header 两条通道均 `413 text/html`；各恰好 1 条 OVERSIZE；无 FORBIDDEN JSON；无对象 |
| CSRF | ✅ 未削弱 | 配置 0 改动；已登录但无 `_csrf` 的 10 MB+1 页面 `403 JSON`；同条件 12 MB+1 为 guard `413`，仅拒绝；CR-003/审计表已限定 |
| 业务上限 10 MB | ✅ | `FileService.java:45,111-113` 0 diff；页面/API 10 MB+1 分别 413 HTML/JSON |
| L5 换行符 | ✅ 代码与文档 | ignore-eol 为空；raw diff 全 CRLF；CR-003:49/102 已改为“为空/raw diff 仅 CRLF” |
| 无死区 | ✅ | guard `12 MB` = `max-file-size: 12MB`；12,582,913 B guard 413；chunked 413 |
| 自动测试 | ✅ | 全量 60/0/0/0（56+4）；定向 4/0/0/0；12 MB+1 用例已去掉 `.with(csrf())` |
| 真实 HTTP | ✅ | 施工脚本 24 PASS；独立探针 22 PASS；审计行 actor/资源/结果齐全 |
| 改动面 | ✅ | `src/main` 4 文件；`db/`、`pom.xml`、`FileService`、`ContentTypeDetector` 0 diff；`src/test` 仅新增 1 文件 |
| 非阻断处置 | ✅ | 6 项已修、1 项记录（卡面）、1 项转 P4-cleanup-B、3 项接受/披露；见 §6.2 |

## 3. F1 闭环逐项核验

### 3.1 卡面 F1 断言（拆成 6 行便于核对）

| # | 断言 | 实测 | 结论 |
|---|---|---|---|
| F1-1 | 文件 `12,582,913 B`（12 MB+1） | `FILE_BYTES=12582913`，探针 A/B 均使用该长度 | ✅ |
| F1-2 | 浏览器 `Accept` + 隐藏域 `_csrf` | 探针 A：`Accept: text/html`，multipart 含 `name="_csrf"` 字段 | ✅ |
| F1-3 | `413 HTML`，不是 `FORBIDDEN JSON` | A：`413 / text/html;charset=UTF-8`，HTML 含“文件超过 10 MB 限制”，不含 `"code":"FORBIDDEN"` | ✅ |
| F1-4 | 恰好一条 `FILE_UPLOAD/DENIED/OVERSIZE` | A：该用户 OVERSIZE `count=1`，audit id `7001`；无重复行 | ✅ |
| F1-5 | 无对象落盘 | A：`files` 行 0，`storage/objects` 0 文件，`storage/tmp` 0 文件 | ✅ |
| F1-6 | header token 行为与隐藏域一致 | B：同文件、`X-CSRF-TOKEN` header、无 `_csrf` 字段 → 同为 `413 text/html`，body 与 A 逐字节相同；每请求 1 条 OVERSIZE（总计 2，`7001/7002`）；无对象 | ✅ |

真实日志：[`target/review-p4-cleanup-a-live/f1-probe.log`](../../target/review-p4-cleanup-a-live/f1-probe.log)：`RESULT: PASS=22 FAIL=0`，用户 `review_f1_1795769465`；审计行 `7000` LOGIN、`7001` A OVERSIZE、`7002` B OVERSIZE、`7003` C CSRF、`7004` D OVERSIZE、`7005` E OVERSIZE。

### 3.2 机制：为什么这次不是 CSRF 403

- `UploadSizeGuardFilter` 注册在 `CsrfFilter` 之前：`src/main/java/com/sfs/config/SecurityConfig.java:102` `addFilterBefore(new UploadSizeGuardFilter(...), CsrfFilter.class)`。
- 对原始 multipart 请求，`shouldNotFilter` 在 `src/main/java/com/sfs/security/UploadSizeGuardFilter.java:62-78` 判断：非 multipart 放行；已解析的 `MultipartHttpServletRequest` 放行；否则 `return contentLength >= 0 && contentLength <= MAX_CONTAINER_BYTES;`。`12,582,913 B` 的文件加上 multipart 边界后 `Content-Length > 12 MB`，返回 `false`，进入过滤。
- `doFilterInternal`（同文件 `:80-91`）只对已登录请求动作：未认证直接放行给后续安全链；已认证则先 `recordCurrentActor(FILE_UPLOAD, FILE, null, DENIED, OVERSIZE)`，再 413。因此 CSRF 过滤器没有机会解析 body，不会出现旧的“容器解析失败 → CSRF 403 且无审计”。
- 413 响应（同文件 `:106-120`）：`Accept` 含 `text/html` 返回本地 HTML 镜像，文案取 `ApiErrors.PAYLOAD_TOO_LARGE` 并用 `HtmlUtils` 转义；否则 JSON。HTML 与 `AppErrorController` 同文案但不共享模板（security 包不反向依赖 controller）。
- 因为 guard 在解析前拒绝，`FileService`、`uploadTooLarge` 都没有执行，故每次请求只有 guard 的一条 OVERSIZE，不会双写；对象也不可能落盘。

### 3.3 自动测试的 F1 用例

`src/test/java/com/sfs/acceptance/UploadSizeGuardAcceptanceTest.java:130-163` 的 `browserTwelveMegabytePlusOneGetsHtml413BeforeCsrf`：

- 用 `multipartBodyWithCsrf(TWELVE_MB + 1)` 构造原始 multipart，文件 `12 MB + 1`，`_csrf` 字段在文件之前（helper `:209-224`）。
- 断言 `413`、`text/html`、冻结文案、无 `"code":"FORBIDDEN"`、`singleOversizeAudit`、`objectFiles().isEmpty()`。
- 定向运行 `Tests run: 4, Failures: 0, Errors: 0, Skipped: 0`，见 `target/review-p4-cleanup-a-live/targeted-test.log`。

**测试强度（已修正）**：原用例带 `.with(csrf())`，请求体里的 `_csrf` 值是占位串 `csrf-token-in-body`；阈值回退到 `>13 MB` 时，CSRF 会因测试后处理器放行，随后 `FileService` 仍给出 413 HTML + 1 条 OVERSIZE，用例仍可能绿。复核修正已删除该后处理器，保留请求体中的占位 `_csrf` 字段：guard 若回退到 `>12 MB`，请求会先到 CSRF 并以 403 JSON 失败，因此用例对阈值敏感。定向 `Tests run: 4` 仍绿；真实容器探针 D（已登录、无 `_csrf`、12 MB+1 → 413）继续作为权威证据。

### 3.4 24 PASS 施工脚本与 22 PASS 独立探针的关系

- 复跑施工脚本 `bash target/p4-cleanup-a-live-rework.sh` → `RESULT: PASS=24 FAIL=0 NOTE=0`，用户 `cleanup_a_1795769436`；覆盖浏览器 10 MB+1、12,582,913 B 隐藏域、14 MB、API 10 MB+1、chunked、已登录无 `_csrf` 的 403、header-token 10 MB+1。
- 施工脚本没有覆盖“header token + 12,582,913 B”；独立探针 B 补上了这一条，且 body 与隐藏域路径逐字节相同。
- 原始施工用户 `cleanup_a_1795768390` 的审计行 `6780-6787` 与复跑用户 `cleanup_a_1795769436` 的 `6992-6999` 同型：各 1 条 LOGIN_SUCCESS、6 条 OVERSIZE、1 条 CSRF；说明结果可重复，不是一次性偶然。

## 4. 审计表 §二 14 项逐项判定

> 下表是本复核文档的判定；审计表 §二 14 项与 §5.1 已按同一证据填写，§五 已按用户原话授权代录，二者一致。

| # | 判定项 | 结论 | 证据与说明 |
|---|---|---|---|
| 1 | CR-003 决策与 2026-11-27 更正 | ✅ | `docs/changes/CR-003-CSRF先手超限.md:20-23` 写明旧 `>13 MB` 造成 12–13 MB 死区、阈值必须对齐 `max-file-size`；`:31-39` 行为表含 12,582,913 B guard 413、chunked 413。CR-003 措辞已在复核修正中更正，见 §6.2 L2。 |
| 2 | 容器参数 | ✅ | `src/main/resources/application.yml:69-70` 仍 `max-file-size: 12MB`、`max-request-size: 13MB`；`:64` 注释写明 guard 用 `max-file-size` 作阈值、业务判定在 FileService。 |
| 3 | guard 行为 | ✅ | `UploadSizeGuardFilter.java:49,62-78,80-91,106-120`：multipart、`Content-Length > 12 MB` 或 chunked 无长度 → 413；按 `Accept` HTML/JSON；仅已登录；写 `FILE_UPLOAD/FILE/DENIED/OVERSIZE`。真实 10 MB+1/12 MB+1/14 MB/chunked 均验证。 |
| 4 | 安全链接线 | ✅ | `SecurityConfig.java:81` CSRF 仍 `csrfTokenRepository`；`:60-63` 仍 `HttpSessionCsrfTokenRepository` + `X-CSRF-TOKEN` + `_csrf`；`:97` ApiAuthenticationFilter、`:102` guard，均只 `addFilterBefore`；无 `disable()`/`ignoringRequestMatchers`；授权规则 `:103-113` 未动。d8a0515 对该文件仅注释。 |
| 5 | 页面 10 MB+1 | ✅ | 真实容器：`413 text/html;charset=UTF-8`，含“文件超过 10 MB 限制”，无 CSRF JSON；`FileService` 侧 OVERSIZE 审计存在（用户 6 条 OVERSIZE 中包含该请求）。 |
| 6 | guard 早拒绝（F1） | ✅ | A/B 的 12,582,913 B → 413 HTML + 各 1 条 OVERSIZE + 无对象；14 MB → 413 HTML（施工/复跑用户）；所有测试用户 `files=0`、探针 `objects=0`，说明 14 MB 也未落对象；代码路径在解析前。 |
| 7 | 容器级 413 审计 | ✅（静态） | `PageController.java:477-493` 的 `uploadTooLarge` 仍写 OVERSIZE 后 302 `/files`；d8a0515 仅 Javadoc 注释。guard 生效后该方法不可达，属 defense-in-depth；直测转入 P4-cleanup-B（测试补强），不改变本卡 60 条基线，见 §6.2 L5。 |
| 8 | API 不受影响 | ✅ | 真实 `Accept: */*` + 10 MB+1 → `413 application/json;charset=UTF-8`，精确体 `{"code":"PAYLOAD_TOO_LARGE","message":"文件超过 10 MB 限制"}`；审计 `7005`。 |
| 9 | CSRF 未削弱 | ✅ | 已登录、无 `_csrf` 的 10 MB+1 页面 → `403 application/json` + `{"code":"FORBIDDEN","message":"拒绝访问"}`，audit `7003` CSRF；配置 0 改动。同条件 12 MB+1 页面 → `413`（guard 先拒，audit `7004` OVERSIZE），仅拒绝、无状态变更。CR-003:36/84 与审计表第 9/14 项已限定为“≤12 MB 仍 403”；匿名分支沿用既有安全链证据（未在本轮完整复跑），不构成 CSRF 放宽。 |
| 10 | 业务上限未动 | ✅ | `FileService.java:45` `10L * 1024 * 1024`；`:111-113` `content.length > MAX_FILE_SIZE` → OVERSIZE + `ApiException.payloadTooLarge()`；`git diff` 对 FileService/ContentTypeDetector 0；10 MB+1 页面/API 均 413。 |
| 11 | L5 换行符 | ✅ | `git diff --ignore-space-at-eol 815f989 06adcf5 -- AppErrorController.java` 为空；`06adcf5..d8a0515` 也为空；raw 160/160 全 CRLF（CR 计数 0→160→160）。代码通过；CR-003:49/102 已更正为“ignore-eol 为空、raw diff 仅 CRLF”，见 §6.2 L2。 |
| 12 | 自动测试 | ✅ | 全量 `TOTAL 60 fail 0 err 0 skip 0`（56+4）；定向 `4/0/0/0`；`git diff --name-status 06adcf5 d8a0515 -- src/test` 仅新增 `UploadSizeGuardAcceptanceTest.java`，现有 56 条未改。卡面 59 为过期计数。 |
| 13 | 改动面 | ✅ | `src/main` 仅 `application.yml`、`SecurityConfig`、`PageController`、`UploadSizeGuardFilter` 4 文件；`AppErrorController` 0 diff；`db/**`、`pom.xml`、`FileService`、`ContentTypeDetector` 0 diff；`src/test` 仅新增 1 文件。 |
| 14 | 真实 HTTP | ✅ | 施工脚本 24 PASS：10 MB+1 HTML、12,582,913 B HTML 无 CSRF JSON、14 MB HTML、chunked HTML、API JSON、已登录无 `_csrf` 的 403、header-token 10 MB+1；独立探针 22 PASS 补 header+12 MB+1 与无 `_csrf` 边界；审计行 actor/资源/结果齐全。 |

统计：**14 ✅ / 0 ❌ / 0 ⚠️**（第 9 项措辞边界与第 11 项文档措辞已在复核修正中闭环；§6.2 保留已接受/转卡项）。

## 5. 特别复核项

### 5.1 CSRF 没被削弱

- **配置未动**：`SecurityConfig.java:60-63` 仍是 `HttpSessionCsrfTokenRepository`、header `X-CSRF-TOKEN`、参数 `_csrf`；`:81` 仍注入该仓库；`:103-113` 授权规则未动。d8a0515 对该文件只有 7 行注释，没有 `csrf.disable()`、没有 `ignoringRequestMatchers`、没有改 token 仓库。
- **无 token 仍被拒**：已登录、无 `_csrf` 的 10 MB+1 页面 → `403 application/json`，body `{"code":"FORBIDDEN","message":"拒绝访问"}`，并写 `ACCESS_DENIED/USER/DENIED/CSRF`（audit `7003`）。这是“无 token 表单仍 403”的直接证据。
- **12 MB+1 的边界**：已登录、无 `_csrf`、12 MB+1 页面 → `413 text/html`（audit `7004` OVERSIZE）。原因是 guard 在 CSRF 之前拒绝，CSRF 根本没有解析 body；请求被拒绝、没有状态变更、没有对象落盘，因此不构成“放宽 CSRF 校验”。但严格字面上，“无 token 一律 403”不成立；正确表述是“已登录、无 `_csrf` 的 ≤12 MB 页面仍 403；12 MB+1 由 guard 413 先拒，仍不产生状态变更”。CR-003:36/84 与审计表第 9/14 项已按此限定（见 §6.2 L3）。
- **抬上限不等于放宽校验**：容器 10→12 MB、11→13 MB 只是让 CSRF 能读到隐藏域 token 并给出正常 403/业务 413；guard 阈值取 `max-file-size` 12 MB，只做“体积早拒绝”；CSRF 的 token 校验、仓库、header/参数名、授权规则全部不变。把“容器能解析 12 MB”误读为“CSRF 放宽”是错的：可解析不等于放行，`10 MB+1` 至总长未超过 12 MB 的区间仍由 `FileService` 10 MB 上限拒绝；总长超过 12 MB 则由 guard 拒绝。

### 5.2 业务上限仍是 10 MB

- `FileService.java:45`：`public static final long MAX_FILE_SIZE = 10L * 1024 * 1024;`
- `FileService.java:111-113`：`if (content.length > MAX_FILE_SIZE) { auditDenied(...OVERSIZE); throw ApiException.payloadTooLarge(); }`
- `git diff 06adcf5 d8a0515 -- src/main/java/com/sfs/service/FileService.java src/main/java/com/sfs/storage/ContentTypeDetector.java db pom.xml` 为 0 字节。
- 真实 10 MB+1 页面 → 413 HTML（FileService 判定），API → 413 JSON 精确体；12 MB+1 由 guard 先拒，不改变“业务上限 10 MB”的语义。

### 5.3 L5 真的只是换行符

- `git diff --ignore-space-at-eol 815f989 06adcf5 -- src/main/java/com/sfs/controller/AppErrorController.java`：空。
- `git diff --ignore-space-at-eol 06adcf5 d8a0515 -- src/main/java/com/sfs/controller/AppErrorController.java`：空。
- `git diff 815f989 06adcf5 -- ...`：160 insertions/160 deletions；CR 计数 `815f989=0`、`06adcf5=160`、工作区 `160`；除 CR 外无文本差异。
- 因此代码层面 L5 正确：`06adcf5` 只把该文件还原为 CRLF，`d8a0515` 没有再动它。
- **CR-003 原措辞已更正**：`:49` 现为“**仅换行符还原为 CRLF**（L5）；`git diff --ignore-space-at-eol` 为空，raw diff 仅为 160/160 的 CRLF 变化”；`:102` 现为“ignore-eol diff 为空（raw diff 仅为 CRLF）”。与实测一致，不再出现“只剩功能差异/仅功能行”的错误表述。

### 5.4 无死区

- guard：`UploadSizeGuardFilter.java:49` `MAX_CONTAINER_BYTES = 12L * 1024 * 1024`；`shouldNotFilter` 对 `Content-Length > 12 MB` 返回 false，对 `<=12 MB` 放行给容器；chunked（`-1`）返回 false。
- 容器：`application.yml:69` `max-file-size: 12MB`，`:70` `max-request-size: 13MB`。12 MB = 12,582,912 B。
- 区间行为（注意“文件字节”与“请求 `Content-Length`”不是同一个数；guard 看总长）：
  - `= 10 MB` 文件：总长 <12 MB，容器解析，`FileService` 的 `>` 不触发，业务可通过（测试点建议补精确边界）。
  - `10 MB + 1` 文件且总长 ≤12 MB：容器解析，`FileService` 413 + OVERSIZE；不会落到 CSRF 403。
  - `10 MB+1` 到接近 12 MB 的文件：总长一旦 >12 MB，改由 guard 413；仍不会落到 CSRF 403。
  - `= 12 MB` 文件：文件加边界后总长 >12 MB，由 guard 413；不会进入容器解析。
  - `12 MB + 1`：guard 413 + OVERSIZE；不会进入 CSRF/解析。
  - `14 MB`：guard 413；不会进入 CSRF/解析。
  - chunked 无 `Content-Length`：guard 413；不会“放行给容器”。
- 旧的 `>13 MB` 阈值造成的 `12–13 MB` 死区（容器拒绝 → CSRF 403、无 OVERSIZE）已消除；CR-003:20-23 已写 2026-11-27 更正。
- 细节：`Content-Length` 是 multipart 总长，含边界/表单字段；极端情况下文件略小于 12 MB 但总长 >12 MB 会被 guard 413。这仍然只是拒绝，且业务上限 10 MB，不会把应接受的文件拒掉；可视为更保守的边界，不是死区。

### 5.5 审计与日志

- 施工用户 `cleanup_a_1795768390`：`6780` LOGIN_SUCCESS；`6781-6785`、`6787` 共 6 条 `FILE_UPLOAD/FILE/DENIED/OVERSIZE`；`6786` `ACCESS_DENIED/USER/DENIED/CSRF`。
- 复跑用户 `cleanup_a_1795769436`：`6992` LOGIN；`6993-6997`、`6999` 共 6 条 OVERSIZE；`6998` CSRF。
- 探针用户 `review_f1_1795769465`：`7000` LOGIN；`7001` A OVERSIZE；`7002` B OVERSIZE；`7003` C CSRF；`7004` D OVERSIZE；`7005` E OVERSIZE。
- 探针用户 `files` 行 0；`storage/objects`、`storage/tmp` 均 0 文件；施工/复跑用户 `files` 行也为 0；`source_ip` 均 `127.0.0.1`。
- 应用启动日志 `target/p4-cleanup-a-live/app.log` 3997 B，无 ERROR；复核首启失败日志已改名为 `target/review-p4-cleanup-a-live/app-first-start-failed-storage-path.log`（`storage root is not usable` / `AccessDeniedException: D:\d`，属复核环境路径失误，不是产品缺陷，未计入判定）。

## 6. 文档同步与遗留观察项

### 6.1 已同步

- `docs/10-spec.md:940-943` §6.4 备注、`:1025-1031` §6.7.7：12 MB/13 MB、guard >12 MB 与 chunked、页面 413 均写 OVERSIZE。
- `docs/20-eval-cases.md:54` TC-R09：补 12,582,913 B 与 chunked。
- `docs/00-progress.md:15-18,42,70,169`、`CHANGELOG.md:62-63`：60/60、24 PASS、F1 闭环。
- 审计表：§二 14 项、§5.1 八条测试点、§五签字栏均已按本复核结果填写；签字按用户 2026-11-27 原话“签字 过”授权代录，回执已生成。
- 复核后修正：`CR-003:36/49/84/101/102`、审计表第 9/14 项、`docs/00-progress.md:16`、`files.html:29`、`UploadSizeGuardAcceptanceTest.java:138-145`（去 `.with(csrf())`）、`tools/check_handoff.py:73`、`docs/00-kickoff.md:182`；全量 `60/0/0/0`、定向 `4/0/0/0`，校验器对 `P4-cleanup-A` 临时 packet `PASS`。

### 6.2 非阻断项处置

| # | 项目 | 处置 | 证据/说明 |
|---|---|---|---|
| L1 | 卡面 59 绿 | 记录为卡面过期；不改代码 | 实测、审计表第 12 项、CR-003、施工包均为 60（56+4）；卡面不在仓库内，建议人工更正为 60。 |
| L2 | CR-003 L5 措辞 | ✅ 已修 | `CR-003:49` 现为“ignore-eol 为空，raw diff 仅为 160/160 的 CRLF”；`:102` 现为“ignore-eol diff 为空（raw diff 仅为 CRLF）”。 |
| L3 | “无 token 仍 403”边界 | ✅ 已修 | `CR-003:36/84` 与审计表第 9/14 项均限定为“已登录、无 `_csrf` 的 ≤12 MB 页面仍 403；12 MB+1 由 guard 413 先拒，仅拒绝、无状态变更”。 |
| L4 | MockMvc 用例强度 | ✅ 已修 | `UploadSizeGuardAcceptanceTest.java:138-145` 删除 `.with(csrf())`；阈值回退到 >12 MB 时请求会 403 JSON，用例失败；定向 4/4 绿。 |
| L5 | `uploadTooLarge` 无直测 | 转 P4-cleanup-B（测试补强） | guard 生效后该分支不可达；本卡新增直测会把 d8a0515 的 60 条基线改为 61，故不在本卡做；§7 第 5 条保留为补强项。 |
| L6 | `files.html` 注释 | ✅ 已修 | `files.html:29` 改为“max-file-size（12MB；仅让 CSRF 读取 token，业务上限仍 10 MB）”；用户可见“单文件 ≤ 10 MB”未动。 |
| L7 | `check_handoff.py` 卡号 | ✅ 已修并验证 | `tools/check_handoff.py:73` 正则 `^P\d+-[A-Za-z0-9]+(?:-[A-Za-z0-9]+)*$`；用 `P4-cleanup-A` 临时 packet 跑校验器 `PASS`。`00-kickoff.md:182` 同步规则。 |
| L8 | 台账状态 | ✅ 已修 | `docs/00-progress.md:16` 现为“返工复核完成（已签字通过，授权代录）”，并记录本轮复核文档、审计表签字与回执路径。 |
| L9 | MockMvc 不执行容器上限 | 接受（既有边界） | F1 权威证据是真实容器 24 PASS + 独立探针 22 PASS；MockMvc 只做逻辑回归。 |
| L10 | 未做真实浏览器点击 | 接受（环境限制） | 已用浏览器等价 `Accept` + 隐藏域 `_csrf` 的 curl 复验；人工签字前可补一次 Chrome 手点，不改变结论。 |
| L11 | 10–12 MB 临时落盘 | 接受（既定策略） | `file-size-threshold: 10MB` 未改；part 在请求期短暂落 `tmp/`，请求结束即删；最终对象仍只在业务通过后加密落盘。 |

## 7. 【增加可靠的测试点】（≤8 条）

1. **真实容器双通道 F1**：`12,582,913 B` 分别用隐藏域 `_csrf` 与 `X-CSRF-TOKEN` header，断言 `413 text/html`、HTML 含冻结文案、无 `"code":"FORBIDDEN"`、每请求恰好 1 条 `FILE_UPLOAD/FILE/DENIED/OVERSIZE`、`files`/`storage/objects` 为 0。可靠理由：这是 F1 的原始失败路径，且能同时锁住“隐藏域”和“header”两种 token 传输。
2. **无 token 边界矩阵**：已登录但无 `_csrf` 时，`10 MB+1` 页面 → `403 JSON` + CSRF 审计；`12 MB+1` 页面 → `413 HTML` + OVERSIZE；已登录 `14 MB` → `413`；三者均断言无对象、无状态变更。匿名场景只断言“被拒绝且无对象”，不预设 401/302/413。可靠理由：把“CSRF 仍拦 ≤12 MB”和“12 MB+1 guard 先拒”钉死，避免把 413 误判为 CSRF 放宽。
3. **尺寸矩阵**：`10 MB` 精确边界（合法 PDF）→ 业务通过并落对象；`10 MB+1` 且总长 ≤12 MB → FileService 413 + OVERSIZE；`12 MB` 文件（总长 >12 MB）→ guard 413；`12 MB+1` → guard 413；`14 MB` → guard 413；chunked 无 `Content-Length` → 413。可靠理由：直接覆盖“无死区”和“业务上限 10 MB”两个核心不变量，防止阈值再次漂移；同时显式区分文件字节与请求总长。
4. **MockMvc 变异敏感测试**：`12 MB+1` 用例已去掉 `.with(csrf())`（已落地）；仍建议在 P4-cleanup-B 增加“把 guard 阈值改成 13 MB 时用例必须失败”的变异测试。可靠理由：只有让测试对阈值敏感，才能防止 F1 回归。
5. **`uploadTooLarge` 纵深防御直测**：直接触发 `MaxUploadSizeExceededException`（或 mock 容器上限），断言 `FILE_UPLOAD/DENIED/OVERSIZE` 恰好 1 条、页面文案不变、302/HTML 行为正确；再断言 guard 已拒绝的请求不会双写。可靠理由：该分支在 guard 后不可达，只有直测才能防止未来 guard 调整后审计丢失。**处置：转 P4-cleanup-B，本卡不新增以保持 60 条基线。**
6. **审计唯一性与字段**：对同一拒绝请求查询 `audit_logs`，断言 action=`FILE_UPLOAD`、resource_type=`FILE`、result=`DENIED`、reason_code=`OVERSIZE`、actor 精确、source_ip 合规、无重复；CSRF 拒绝单独为 `ACCESS_DENIED/USER/DENIED/CSRF`。可靠理由：F1 要求“恰好一条”，且审计是安全事件的事实来源，不能只断言 HTTP 状态。
7. **静态契约 CI**：断言 `FileService.MAX_FILE_SIZE == 10 MB`、`application.yml` 的 `max-file-size: 12MB`/`max-request-size: 13MB`、guard 常量 `== 12 MB`、`addFilterBefore(guard, CsrfFilter.class)` 存在、CSRF 仓库/header/参数名未变、`AppErrorController` 的 `--ignore-space-at-eol` diff 为空、`src/main` 改动在白名单内。可靠理由：这些是“无死区/不削弱 CSRF/不越界改动”的机器可验契约，成本低、回归早。
8. **HTTP 边缘与安全头**：chunked multipart、`Expect: 100-continue`、`Accept: text/html` vs `*/*`、缺失/畸形 boundary、无 `Content-Length`；断言 413 HTML/JSON 正确、CSP/X-Frame-Options/Referrer-Policy/Permissions-Policy 存在、无堆栈/路径泄漏、无对象落盘。可靠理由：真实浏览器/代理的边缘行为最容易绕过“只看正常 multipart”的测试。

## 8. 证据清单

| 证据 | 位置/命令 | 结果 |
|---|---|---|
| 全量测试 | `source target/test-env.sh && ./tools/mvn.cmd -q test`；复核修正后最终日志 `target/review-p4-cleanup-a-fulltest-final.log` | `TOTAL 60 fail 0 err 0 skip 0`（56+4） |
| 定向测试 | `./tools/mvn.cmd -q -Dtest=UploadSizeGuardAcceptanceTest test`；`target/review-p4-cleanup-a-targeted-final.log` | `Tests run: 4, Failures: 0, Errors: 0, Skipped: 0` |
| 复核后修正检查 | `python tools/check_handoff.py target/check-handoff-p4-cleanup-a.txt`；`git diff --cached --stat` | 校验器 `PASS`（卡号 `P4-cleanup-A`）；复核修正共 10 文件、254 insertions/13 deletions（含复核文档） |
| 施工脚本复跑 | `bash target/p4-cleanup-a-live-rework.sh`；`target/review-p4-cleanup-a-live/rerun-rework-script.log` | `RESULT: PASS=24 FAIL=0 NOTE=0`，用户 `cleanup_a_1795769436` |
| 独立 F1 探针 | `bash target/review-p4-cleanup-a-live/f1-probe.sh`；`target/review-p4-cleanup-a-live/f1-probe.log` | `RESULT: PASS=22 FAIL=0`，用户 `review_f1_1795769465` |
| 施工原始证据 | `target/p4-cleanup-a-live/rework-result.txt`、`audit-rows.txt`、`page-chunked.verbose`、`app.log` | 24 PASS；审计 `6780-6787`；chunked 413 HTML（Content-Length 608）；启动日志无 ERROR |
| 审计库 | `SELECT id,actor_name,action,result,reason_code ...` | 施工/复跑用户各 6 条 OVERSIZE + 1 条 CSRF；探针 `7000-7005` 为 4 条 OVERSIZE + 1 条 CSRF |
| 静态 diff | `git diff 06adcf5 d8a0515 -- src/main`；`git diff 06adcf5 d8a0515 -- FileService ContentTypeDetector db pom.xml`；`git diff --ignore-space-at-eol ... AppErrorController.java` | `src/main` 4 文件；业务/DB/pom 0；ignore-eol 空 |
| 测试改动面 | `git diff --name-status 06adcf5 d8a0515 -- src/test` | 仅 `UploadSizeGuardAcceptanceTest.java` |
| 上一轮文档 | `docs/reviews/P4-cleanup-A-复核.md` | 261 行，结论“建议打回”；d8a0515 未改 |
| 审计表 | `docs/reviews/P4-cleanup-A-审计表.md` | 202 行；§二 14 项、§5.1、§五已填写并授权代录 |

## 9. 对上一轮 L1–L7 的回应

| 上一轮 | 状态 | 说明 |
|---|---|---|
| L1（阻断，F1） | ✅ 已闭环 | 12,582,913 B 隐藏域/header 均 413 HTML、恰好 1 条 OVERSIZE、无对象；见 §3。 |
| L2（chunked 放行） | ✅ 已处理 | guard 对无 `Content-Length` 的 chunked 直接 413；真实脚本验证。 |
| L3（匿名 401/302 措辞） | ✅ 已限定 | 审计表第 9/14 项与 CR-003:36/84 已改为“已登录、无 `_csrf` 的 ≤12 MB 页面仍 403；12 MB+1 由 guard 413 先拒”；见 §6.2 L3。 |
| L4（缺 12 MB+1 测试） | ✅ 已补并修强度 | 新增第 4 条测试；已去掉 `.with(csrf())`，阈值回退时会 403 失败；真实容器仍是权威。 |
| L5（files.html 注释） | ✅ 已修 | `files.html:29` 改为 12MB 容器上限 + 业务 10 MB；用户可见文案未动。 |
| L6（10–12 MB 临时落盘） | 接受（披露） | `file-size-threshold: 10MB` 未改；已披露，未在本卡处理。 |
| L7（未做真实浏览器点击） | 接受（环境限制） | 用 curl 等价 Accept + 隐藏域复验；人工签字前可补手点。 |

## 10. 复核签字（授权代录）

| 角色 | 姓名 | 日期 | 签字 |
|---|---|---|---|
| 复核人 | Daybreak（授权代录） | 2026-11-27 | ☑ 通过 |
| 复核窗口 | 用户授权（原话“签字 过”） | 2026-11-27 |  |

最终结论（人工填写）：☑ 通过　☐ 打回　☐ 证据不足

> 本栏按用户 2026-11-27 原话“签字 过”授权代录；技术复核由 AI 完成，签字归属用户。回执已生成：`target/P4-cleanup-A-复核回执.txt`。全部遗留见 §6.2 与回执；签署与回执均以该原话为授权凭据。
