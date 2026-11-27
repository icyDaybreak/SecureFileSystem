# P4-cleanup-A 浏览器超限 413 与审计复核文档

> **复核对象**：commit `06adcf5`（`fix: P4-cleanup-A 浏览器超限 413 与审计`）。
> **审计表**：[P4-cleanup-A-审计表.md](P4-cleanup-A-审计表.md)。
> **复核方式**：静态走查（配置 → 安全链 → 过滤器 → Controller → Service 全链路）+ 全量 Maven 测试（真实 MySQL）+ 独立启动应用（`127.0.0.1:18084`）的真实容器 HTTP 矩阵 + 独立边界探针 + 库审计核对 + `git diff` 空白/换行符核对。
> **约束**：复核期间未修改 `src/main`、`src/test`；只新增 `target/` 下的证据文件与本复核文档；应用进程在复核结束后停止；**未签字，未生成复核回执**。
> **日期**：2026-11-27。
> **说明**：本文档是复核窗口的技术判定底稿，不是签字页。签字栏在 §8 留空；审计表 §二/§五 同样保持空白，待人工填写。

**技术结论：建议打回（窄范围返工）。**

主体项 12/14 达标；**第 7 项 ❌**；第 9 项 ⚠️（措辞与匿名页面实际状态不符）。阻断项 **F1**：`12 MB + 1 … 13 MB`（更准确地说：文件 >12 MB 且请求总长 ≤13 MB）的浏览器隐藏域 `_csrf` 路径仍是 **403 JSON**，且没有 `FILE_UPLOAD/DENIED/OVERSIZE` 审计；CR-003 行为表与审计表第 7 项把它写成“容器 413 → `uploadTooLarge` 302 + 审计”，与实测不符。该问题不影响 CSRF 的拒绝语义，也不改变 10 MB 业务上限，但属于本卡明列的验收项未达成，不能按“已验收”签字。

---

## 1. 结论摘要

| 复核项 | 结果 | 依据 |
|---|---|---|
| 全量测试 | ✅ 59 / 0 failure / 0 error / 0 skipped | 本次复跑，退出码 0；`target/surefire-reports/*.txt` |
| 新增测试 | ✅ 3 / 0 / 0 / 0 | [`UploadSizeGuardAcceptanceTest.txt`](../../target/surefire-reports/com.sfs.acceptance.UploadSizeGuardAcceptanceTest.txt) |
| 浏览器式 `10 MB + 1` | ✅ 413 HTML + 冻结文案，无 CSRF JSON | 真实容器；[`page-10mb1.html`](../../target/p4-cleanup-a-live/page-10mb1.html) |
| API `10 MB + 1` | ✅ 413 JSON 原样 | 真实容器；[`api-10mb1.json`](../../target/p4-cleanup-a-live/api-10mb1.json) |
| 浏览器式 `14 MB` | ✅ guard 413 HTML | 真实容器；[`page-14mb.html`](../../target/p4-cleanup-a-live/page-14mb.html) |
| 无 token 的 `10 MB + 1` 页面表单 | ✅ 403 JSON | 真实容器；[`no-token.json`](../../target/p4-cleanup-a-live/no-token.json) |
| 浏览器式 `12 MB + 1`（隐藏域 `_csrf`） | ❌ **403 JSON，无 OVERSIZE 审计** | 独立探针；[`twelveplus.headers`](../../target/review-p4-cleanup-a/twelveplus.headers)、[`twelveplus.body`](../../target/review-p4-cleanup-a/twelveplus.body) |
| 浏览器式 `12 MB + 1`（`X-CSRF-TOKEN` header） | ✅ 302 `/files` + flash + OVERSIZE（header/query 等非 body 路径可达；本次实测 header） | 独立探针；[`twelveplus-header.headers`](../../target/review-p4-cleanup-a/twelveplus-header.headers) |
| CSRF 未被放宽 | ✅ 无 token 仍 403；CSRF 开关/仓库/参数名 0 改动 | `SecurityConfig` diff；库行 6453/6447 |
| 业务上限仍 10 MB | ✅ `FileService.MAX_FILE_SIZE = 10L * 1024 * 1024` | 源码 + 0 diff |
| L5 仅换行符 | ✅ `--ignore-space-at-eol` / `--ignore-cr-at-eol` 均为空 | `git diff` + CR 计数 |
| 改动面 | ✅ `src/main` 仅 5 个文件；`db`/`pom`/`FileService`/`ContentTypeDetector` 0 diff | `git diff --name-status` |
| 真实 HTTP（施工脚本） | ✅ 14 PASS / 0 FAIL / 0 NOTE | [`evidence.txt`](../../target/p4-cleanup-a-live/evidence.txt) |
| 真实 HTTP 覆盖完整性 | ⚠️ 未覆盖 `12 MB + 1`，因此 14 PASS 不能支撑第 7 项 | 脚本与探针对照 |

**计数：✅ 12 项，❌ 1 项，⚠️ 1 项（按审计表 §二 14 项计）。**

---

## 2. 阻断项 F1：`12 MB + 1 … 13 MB` 浏览器路径仍被 CSRF 判 403，且无 OVERSIZE 审计

> 精确边界：文件 part 超过 `max-file-size: 12MB`（12,582,912 B），但请求总长仍未超过 `max-request-size: 13MB`（13,631,488 B）。文件达到 13 MB 时请求通常已超 13 MB，会先被 guard 拒绝；因此问题窗口是“文件 >12 MB 且请求 ≤13 MB”。

### 2.1 实测结果

真实容器（`127.0.0.1:18084`，jar 启动），同一有效会话、同一 `_csrf` token；`Accept` 使用浏览器等价头；multipart 中 `_csrf` 放在文件字段**之前**（与真实浏览器隐藏域顺序一致）：

| # | 请求 | 文件字节 | 结果 | 审计 |
|---|---|---|---|---|
| A | `POST /files`，隐藏域 `_csrf`，`10 MB + 1` | 10,485,761 | **413 HTML**“文件超过 10 MB 限制” | `FILE_UPLOAD/DENIED/OVERSIZE`（FileService） |
| B | `POST /files`，隐藏域 `_csrf`，恰好 `12 MB` | 12,582,912 | **413 HTML** 同文案 | `FILE_UPLOAD/DENIED/OVERSIZE`（FileService） |
| C | `POST /files`，隐藏域 `_csrf`，`12 MB + 1` | 12,582,913 | **403 JSON** `{"code":"FORBIDDEN","message":"拒绝访问"}` | **仅 `ACCESS_DENIED/USER/DENIED/CSRF`；无 OVERSIZE** |
| D | 同 C，但 `X-CSRF-TOKEN` 放 header | 12,582,913 | **302 `/files`**；跟随页面含“文件超过 10 MB 限制” | `FILE_UPLOAD/DENIED/OVERSIZE`（`uploadTooLarge`） |
| E | `POST /files`，隐藏域 `_csrf`，`13 MB + 1` | 13,631,489 | **413 HTML** 同文案 | `FILE_UPLOAD/DENIED/OVERSIZE`（guard） |
| F | `POST /files`，隐藏域 `_csrf`，`14 MB` | 14,680,064 | **413 HTML** 同文案 | `FILE_UPLOAD/DENIED/OVERSIZE`（guard） |
| G | `POST /files`，无 `_csrf`，`10 MB + 1` | 10,485,761 | **403 JSON** 同体 | `ACCESS_DENIED/USER/DENIED/CSRF` |

C 的响应头与体（节选）：

```text
HTTP/1.1 403
Content-Type: application/json;charset=UTF-8
Content-Length: 45

{"code":"FORBIDDEN","message":"拒绝访问"}
```

C 对应的库行（[`audit-6450-6454.txt`](../../target/review-p4-cleanup-a/audit-6450-6454.txt)）：

```text
6453  cleanup_a_1795766197  ACCESS_DENIED  USER  DENIED  CSRF       127.0.0.1  2026-11-27 15:59:12.932
```

C 没有任何 `FILE_UPLOAD` 行，更没有 `OVERSIZE` 行。D 的库行为 `6452 FILE_UPLOAD/FILE/DENIED/OVERSIZE`，证明 `uploadTooLarge` 的审计代码本身能工作，但只在 token 走 header/query 等非 body 路径时被触发（本次实测 `X-CSRF-TOKEN` header）。

> 说明：C 也复测了“`_csrf` 字段在文件之前”的顺序，仍是 403；因此不是 curl 字段顺序造成的假象。随后用同一 cookie/token 上传一个小文件得到 302 + 成功审计（库行 6454），证明会话与 token 本身有效。

### 2.2 机制

1. `spring.servlet.multipart.max-file-size: 12MB` = `12 * 1024 * 1024 = 12,582,912` 字节；`twelveplus.pdf` 为 `12,582,913` 字节，刚好超过 **文件 part** 上限 1 字节。请求总大小约 12.58 MB，**仍小于** `max-request-size: 13MB`。
2. 浏览器把 `_csrf` 放在 multipart body。`CsrfFilter` 取参数时触发 multipart 解析；容器在解析到超限 part 时失败，CSRF 侧看到的是“token 缺失/不可读”，于是走 `AccessDeniedHandler`，返回 403 JSON。`MaxUploadSizeExceededException` 没有到达 `PageController.uploadTooLarge`，所以没有 302，也没有新增的 OVERSIZE 审计。
3. 把 token 改放 `X-CSRF-TOKEN` header 时，`CsrfFilter` 不解析 body；进入 MVC 参数解析后容器才抛 `MaxUploadSizeExceededException`，由 [`PageController.java:485-490`](../../src/main/java/com/sfs/controller/PageController.java#L485-L490) 处理为 302 + flash + 审计。这正好反证了 C 的 403 来自“CSRF 读 body 时解析失败”，而不是 `uploadTooLarge` 分支。
4. 若“12–13 MB”指**请求总大小**而文件不超过 12 MB（例如恰好 12 MB 文件），则走 FileService 的 10 MB 判定，得到 413 HTML + OVERSIZE（B 行），`uploadTooLarge` 同样不执行。也就是说，无论按文件大小还是请求大小理解，CR-003 所写的“容器 413 → `uploadTooLarge` 302 + 文案 + 审计”都不成立；真正被新增的 `uploadTooLarge` 审计只在 header/query token 等非普通浏览器路径可达。

`application.yml` 自己的注释也承认了 CSRF 先手解析失败的机制：

> [`application.yml:58-64`](../../src/main/resources/application.yml#L58-L64)：`with a 10 MB container cap the part fails to parse while CsrfFilter reads that parameter, so the request is rejected as CSRF 403 before the application can answer 413. 12/13 MB lets parsing finish...`

这段注释解释的是 `10 MB + 1` 为什么需要抬到 12/13 MB，但没有覆盖“文件本身超过 12 MB”的窗口；`max-file-size: 12MB` 使 `12 MB + 1` 仍然在 CSRF 读 token 时解析失败。

### 2.3 为什么现有测试没抓到

- 新增的 3 条测试分别是：`10 MB + 1` 浏览器（文件小于 12 MB）、`14 MB` guard、`10 MB + 1` API（[`UploadSizeGuardAcceptanceTest.java:53-139`](../../src/test/java/com/sfs/acceptance/UploadSizeGuardAcceptanceTest.java#L53-L139)）。**没有 `12 MB + 1`。**
- 该测试用 MockMvc；MockMvc 不执行 Tomcat 的 `max-file-size`/`max-request-size`，且 `with(csrf())` 直接提供 token，因此无法复现“容器解析 part 失败 → CSRF 403”的顺序。施工侧的 14 PASS 真实 HTTP 脚本也只测 `10 MB + 1` 与 `14 MB`，恰好跨过了 12–13 MB 窗口。
- 现有 56 条测试也不覆盖容器级 `12 MB + 1` 的浏览器路径。

### 2.4 影响

- 浏览器用户上传 `12 MB + 1` 至请求总长 13 MB 的文件时，看到的是 JSON“拒绝访问”，不是 413 HTML；与卡面“浏览器超限 413”的目标不一致。
- 该区间没有任何 `OVERSIZE` 审计，事后无法从审计表区分“CSRF token 缺失”与“文件超限”；第 7 项的审计承诺未达成。
- 不是 CSRF 放宽：C/G 都是拒绝，且没有状态变更；也不是业务上限变化（仍 10 MB）。问题是**响应形态 + 审计 + 文档口径**，不是安全绕过。

### 2.5 返工建议（供施工窗口选择，需重新复核）

- **方案 A（最小改动，推荐评估）**：把 guard 的阈值从 `>13 MB` 下调到 `>12 MB`（保留 `max-request-size: 13MB`）。这样 `12 MB + 1` 在 CSRF 之前被 guard 以 413 HTML + OVERSIZE 拒绝，普通浏览器不再看到 403；但 guard 语义从“只兜 >13 MB”变为“兜 >12 MB”，需要同步 CR-003/审计表/测试。
- **方案 B**：把 `max-file-size` 抬到 `13MB`（`max-request-size` 相应留余量），让 `12–13 MB` 文件能完成解析，由 FileService 的 10 MB 判定返回 413 HTML + OVERSIZE；此时 `uploadTooLarge` 只服务请求级超限，仍需单独验证。该方案会改变“容器 12/13”的参数口径。
- **方案 C**：浏览器表单改用 header/query 传 CSRF token，避免 CSRF 读 multipart body；`uploadTooLarge` 的 302 + flash + 审计即可达。但这会改变 CSRF token 的传输方式，影响面大于本卡。
- **方案 D（范围变更）**：如果人工接受 `12–13 MB` 浏览器仍为 403 JSON，则必须删除 CR-003 第 28 行的“302 + 审计”表述，并把第 7 项改为“仅 header token 路径可达/不承诺浏览器路径”，作为明确的已知限制另行签字。按当前卡面验收，这不满足“容器级 413 审计”。

---

## 3. 逐项判定（对应审计表 §二 14 项）

| # | 判定项 | 结论 | 证据 | 遗留/备注 |
|---|---|---|---|---|
| 1 | CR-003 | ✅ | [`CR-003.md:18`](../changes/CR-003-CSRF先手超限.md#L18)、[`:26-29`](../changes/CR-003-CSRF先手超限.md#L26-L29)、[`:36-39`](../changes/CR-003-CSRF先手超限.md#L36-L39) 记录了 12/13 MB、业务仍 10 MB、guard 只兜 >13 MB 的决策与理由 | 其行为表第 28 行与实测不符，见 F1；决策本身成立 |
| 2 | 容器参数 | ✅ | [`application.yml:58-66`](../../src/main/resources/application.yml#L58-L66)：`max-file-size: 12MB`、`max-request-size: 13MB`，注释写明“容器上限仅用于让 CSRF 读取 token，业务判定见 FileService” | 注释未覆盖“文件 >12 MB”窗口 |
| 3 | guard 行为 | ✅ | [`UploadSizeGuardFilter.java:42`](../../src/main/java/com/sfs/security/UploadSizeGuardFilter.java#L42)、[`:55-63`](../../src/main/java/com/sfs/security/UploadSizeGuardFilter.java#L55-L63)、[`:66-75`](../../src/main/java/com/sfs/security/UploadSizeGuardFilter.java#L66-L75)、[`:91-110`](../../src/main/java/com/sfs/security/UploadSizeGuardFilter.java#L91-L110)：multipart、`Content-Length > 13 MB`、已登录、HTML/JSON、OVERSIZE | `Content-Length < 0`（chunked）放行，靠容器/CSRF 兜底，见 L2 |
| 4 | 安全链接线 | ✅ | [`SecurityConfig.java:59-65`](../../src/main/java/com/sfs/config/SecurityConfig.java#L59-L65) token 仓库/header/参数名未动；[`:72-101`](../../src/main/java/com/sfs/config/SecurityConfig.java#L72-L101) 仅新增 guard 的 `addFilterBefore`；ApiAuthenticationFilter 为既有过滤器；CSRF 开关/授权规则未动 | guard 在 CsrfFilter 之前，仅拒绝 >13 MB，见 §4.1 |
| 5 | 页面 413 | ✅ | [`PageController.java:202-208`](../../src/main/java/com/sfs/controller/PageController.java#L202-L208) 对 413 返回 `AppErrorController.html(413, ...)`；真实容器 `10 MB + 1` → 413 HTML + 冻结文案，无 CSRF JSON；FileService OVERSIZE 审计存在 | 仅 10 MB+1 路径；12 MB+1 见 F1 |
| 6 | guard 早拒绝 | ✅ | 真实容器 `14 MB` → 413 HTML；guard 在 CsrfFilter 之前直接返回，未进入业务；OVERSIZE 审计存在（库行 6448/6449 等） | 未单独插桩证明“未解析”，依据过滤器顺序与无业务日志；chunked 例外见 L2 |
| 7 | 容器级 413 审计 | ❌ | `12 MB + 1` 浏览器隐藏域 `_csrf` → 403 JSON，仅 CSRF 审计（库行 6453），无 OVERSIZE；`X-CSRF-TOKEN` 时才 302 + OVERSIZE（6452）；恰好 12 MB 时由 FileService 413 + OVERSIZE（6455），`uploadTooLarge` 未执行 | **F1；阻断项** |
| 8 | API 不受影响 | ✅ | 真实容器 `Accept: */*` 的 `10 MB + 1` → 413 JSON 精确体；[`api-10mb1.json`](../../target/p4-cleanup-a-live/api-10mb1.json) | 未覆盖 API 的 12–13 MB；建议加测试点 |
| 9 | CSRF 未削弱 | ⚠️ | 无 token 的页面表单仍 403 JSON；`SecurityConfig` 的 CSRF 仓库/header/参数名/开关 0 改动；匿名 API 14 MB 仍 401 JSON | 审计表“匿名请求仍走 401/302”不准确：匿名页面 `10 MB + 1` 实测 403 JSON（CSRF），这是既有行为、非本卡回归；见 L3 |
| 10 | 业务上限未动 | ✅ | [`FileService.java:45`](../../src/main/java/com/sfs/service/FileService.java#L45) `MAX_FILE_SIZE = 10L * 1024 * 1024`；[`:111-113`](../../src/main/java/com/sfs/service/FileService.java#L111-L113) `content.length > MAX_FILE_SIZE` + OVERSIZE + 413；`git diff` 对 FileService/ContentTypeDetector/db/pom 为空 | 无 |
| 11 | L5 换行符 | ✅ | `git diff --ignore-space-at-eol` 与 `--ignore-cr-at-eol` 均为 0 字节；父 blob CR 0，HEAD/工作区 CR 160；完整 diff 325 行 | 纯 CRLF 归一；无功能差异 |
| 12 | 自动测试 | ✅ | 新增 3/3 绿；全量 59/0/0/0；现有 56 条测试 0 改动；`src/test` 仅新增一个文件 | 新测试未覆盖 12 MB+1；MockMvc 不执行容器上限，见 L4 |
| 13 | 改动面 | ✅ | `src/main` 仅 `application.yml`、`SecurityConfig`、`PageController`、`AppErrorController`、新 `UploadSizeGuardFilter`；`db/**`、`pom.xml`、`FileService`、`ContentTypeDetector` 0 diff；`src/test` 仅新增 `UploadSizeGuardAcceptanceTest` | `files.html` 注释仍写 10MB，见 L5 |
| 14 | 真实 HTTP | ✅ | 施工脚本复跑 14 PASS / 0 FAIL / 0 NOTE；10 MB+1 HTML、API JSON、14 MB guard、无 token 403 均复现 | 脚本未覆盖 12 MB+1，不能支撑第 7 项；见 L4 |

---

## 4. 专项核对

### 4.1 CSRF 没有被削弱

- **配置层**：`SecurityConfig` 仍使用 [`HttpSessionCsrfTokenRepository`](../../src/main/java/com/sfs/config/SecurityConfig.java#L59-L65)，header 名仍 `X-CSRF-TOKEN`，参数名仍 `_csrf`；`.csrf(...)` 只设置 repository，没有 `ignoringRequestMatchers`、没有关闭 CSRF、没有放宽授权规则（[`:80-112`](../../src/main/java/com/sfs/config/SecurityConfig.java#L80-L112)）。
- **行为层**：无 token 的 `10 MB + 1` 页面表单 → 403 JSON；无 token 的 12 MB+1（隐藏域缺失）同样 403；匿名 API 14 MB → 401 JSON。CSRF 仍然拒绝，而不是放行。
- **顺序层**：guard 在 CsrfFilter 之前，对已登录且 `Content-Length > 13 MB` 的 multipart 请求直接 413，确实“越过”了 CSRF 校验；但它只做拒绝 + 审计，不进入任何 controller/service，不产生状态变更，因此不是“放宽校验”。这一点应在测试中固定：**guard 命中的请求必须无业务副作用**。
- **F1 的 403 不是 CSRF 被削弱，而是 CSRF 读不到一个实际存在的 token**：容器在解析超限 part 时失败，token 参数不可读；CSRF 仍按“无 token”拒绝。这解释了“抬容器上限 ≠ 放宽校验”，但也说明仅抬到 12/13 MB 并不能覆盖文件 >12 MB 的窗口。

### 4.2 业务上限仍是 10 MB

- [`FileService.java:45`](../../src/main/java/com/sfs/service/FileService.java#L45)：`public static final long MAX_FILE_SIZE = 10L * 1024 * 1024;`（10,485,760）。
- [`FileService.java:111-113`](../../src/main/java/com/sfs/service/FileService.java#L111-L113)：`if (content.length > MAX_FILE_SIZE) { auditDenied(..., OVERSIZE); throw ApiException.payloadTooLarge(); }`。
- `git diff HEAD^ HEAD -- FileService.java ContentTypeDetector.java db pom.xml` 为 0 字节；未发现 10 MB 判定被改。
- 真实容器：10,485,761 → 413 HTML/JSON；12,582,912 → 413 HTML（FileService）。10,485,760 是业务上限（判定为 `>` 才拒绝），本次未单独取 201 样本，测试点 2 将其列为待补边界。

### 4.3 L5 确实只是换行符

- `git diff --ignore-space-at-eol HEAD^ HEAD -- src/main/java/com/sfs/controller/AppErrorController.java` → 空。
- `git diff --ignore-cr-at-eol ...` → 空。
- 父提交 blob 的 CR 数为 0；HEAD blob 为 160；工作区为 160。完整 diff 325 行，全部是行尾差异。
- 结论：L5 只改了 CRLF，没有功能改动；该项 ✅。

### 4.4 413 审计

- `10 MB + 1` 页面/接口：FileService 写 `FILE_UPLOAD/FILE/DENIED/OVERSIZE`（库行 6443/6444 等，本次复跑也有）。
- `14 MB` guard：guard 写同一条审计（库行 6445/6448/6449 等）。
- `12 MB + 1` 隐藏域：**无** OVERSIZE，只有 CSRF（6453）。
- `12 MB + 1` header：`uploadTooLarge` 写 OVERSIZE（6452）。
- `12 MB` 整：FileService 写 OVERSIZE（6455）。
- 审计字段：actor 为真实用户、`action=FILE_UPLOAD`、`resource_type=FILE`、`result=DENIED`、`reason_code=OVERSIZE`、`source_ip=127.0.0.1`；未见对象落盘。

---

## 5. 遗留与观察项

| 编号 | 级别 | 内容 | 处理建议 |
|---|---|---|---|
| **L1** | **阻断（F1）** | `12 MB + 1 … 13 MB`（文件 >12 MB 且请求 ≤13 MB）的浏览器隐藏域 `_csrf` → 403 JSON，无 OVERSIZE；CR-003 第 28 行与审计表第 7 项写成 302 + 审计，不实 | 按 §2.5 方案 A/B/C 返工，或按方案 D 做范围变更并重写文档；返工后重跑真实容器 12 MB+1 用例 |
| L2 | 非阻断（边界） | guard 对 `Content-Length < 0`（chunked）放行；`>13 MB` 已登录请求在 CSRF 之前被 413（仅拒绝，无状态变更） | 增加 chunked 用例，确认容器/CSRF 仍拒绝且无副作用；文档写明“guard 只兜有 Content-Length 的请求” |
| L3 | 非阻断（措辞） | 审计表第 9 项“匿名请求仍走安全链的 401/302”不准确：匿名页面 `10 MB + 1` 实测 403 JSON（CSRF），匿名 API 14 MB 为 401 JSON | 把第 9 项改为“API 匿名 401；页面匿名仍由 CSRF 403 拒绝”；这是既有行为，不是本卡回归 |
| L4 | 非阻断（测试缺口） | 新增 3 条测试没有 12 MB+1；MockMvc 不执行容器 multipart 上限；14 PASS 脚本也只测 10 MB+1 与 14 MB | 加真实容器 12 MB+1 用例（见 §6 第 1、2 条）；MockMvc 用例不能替代 |
| L5 | 非阻断（文档） | [`files.html:26-31`](../../src/main/resources/templates/files.html#L26-L31) 注释仍写 `max-file-size（10MB）`，实际配置 12MB；用户可见文案“单文件 ≤ 10 MB”仍正确；模板不在本卡允许清单 | 后续文档/展示卡同步注释，不在本卡返工范围 |
| L6 | 非阻断（观察） | `file-size-threshold: 10MB` 未改；10–12 MB part 可能在请求期短暂落 `tmp/`，请求结束即删，最终对象仍只在业务通过后加密落盘 | 已披露；如担心明文临时文件，另开卡评估阈值/内存策略 |
| L7 | 非阻断（流程） | 未做真实浏览器可视化点击；本次用真实容器 HTTP + 浏览器等价 `Accept` + 隐藏域 `_csrf` + 渲染 HTML 验证 | 人工签字前可补一次浏览器手点；不改变 F1 的结论 |

---

## 6. 【增加可靠的测试点】（≤8 条）

1. **真实容器 `12 MB + 1` 浏览器路径（当前会红）**：登录后 `POST /files`，`Accept: text/html,...`，multipart 隐藏域 `_csrf` 放在文件前，文件 `12,582,913` 字节，请求总长 `<13 MB`；断言 **413 HTML**、文案“文件超过 10 MB 限制”、无 `FORBIDDEN` JSON、恰好一条 `FILE_UPLOAD/DENIED/OVERSIZE`、无对象落盘。该用例直接覆盖 F1，修复前必须红。
2. **真实容器边界矩阵**：`10,485,760` → 201；`10,485,761` → 413 HTML + OVERSIZE；`12,582,912` → 413 HTML + OVERSIZE；`12,582,913` → 413 HTML + OVERSIZE（修复后）；`13,631,488` → 413 HTML；`13,631,489` → 413 HTML（guard）+ OVERSIZE。每档断言状态、Content-Type、精确文案、审计条数、对象是否存在。
3. **API 与页面双通道一致性**：同一组边界文件分别打 `/api/files`（`Accept: */*`）与 `/files`（浏览器 Accept）；API 始终 JSON 精确体，页面始终 HTML 精确文案；两边都不得出现对方的 content-type。
4. **CSRF 语义回归**：无 token 的 `10 MB + 1` 页面 → 403 JSON；无 token 的 `12 MB + 1` 页面 → 403 JSON；无 token 的 API → 401/403 既有语义；`X-CSRF-TOKEN` header 与隐藏域 `_csrf` 在 10 MB+1 下都能完成 CSRF 校验；CSRF 仓库/header/参数名断言未变。
5. **413 审计唯一性与字段完整性**：每个 413 路径恰好一条 `FILE_UPLOAD/FILE/DENIED/OVERSIZE`，actor 为真实用户（非 `system`/空）、`source_ip` 非空；同一请求不得重复写；CSRF 403 路径不得写 OVERSIZE；不得产生 `file_objects`/存储对象。
6. **guard 预解析与 chunked 边界**：`13 MB + 1` 与 `14 MB` 使用截断/畸形 multipart，断言 guard 直接 413、无 500、无业务日志；`Transfer-Encoding: chunked`（无 Content-Length）时确认不会绕过容器/业务上限，且 CSRF 语义不被放宽。
7. **静态回归（CI 可执行）**：断言 `FileService.MAX_FILE_SIZE == 10 * 1024 * 1024` 且 `content.length > MAX_FILE_SIZE` 分支存在；`git diff` 对 `FileService.java`、`ContentTypeDetector.java`、`db/**`、`pom.xml` 为空；`AppErrorController` 的 `git diff --ignore-cr-at-eol`/`--ignore-space-at-eol` 为空，工作区 CRLF 计数符合预期；`src/main` 变更文件集合等于允许清单。
8. **换行符与改动面联合检查**：在 CI 中同时跑 `git diff --check`、`--ignore-space-at-eol`、`--ignore-cr-at-eol`，并断言 `src/test` 只新增预期测试文件；防止下次再出现“325 行 diff 其实只是 CRLF”或“新增文件绕过允许清单”的噪声。

---

## 7. 证据清单

### 7.1 自动测试

| 命令 | 结果 |
|---|---|
| `source target/test-env.sh && ./tools/mvn -q test` | 退出码 0；surefire 汇总 **59 / 0 failure / 0 error / 0 skipped** |
| `source target/test-env.sh && ./tools/mvn -q -Dtest=UploadSizeGuardAcceptanceTest test` | **3 / 0 / 0 / 0**，0.793 s |

证据：[`target/surefire-reports/`](../../target/surefire-reports/)、[`UploadSizeGuardAcceptanceTest.txt`](../../target/surefire-reports/com.sfs.acceptance.UploadSizeGuardAcceptanceTest.txt)。

### 7.2 真实容器 HTTP

- 施工脚本复跑：`bash target/p4-cleanup-a-live.sh` → `RESULT: PASS=14 FAIL=0 NOTE=0`。
- 证据：[`evidence.txt`](../../target/p4-cleanup-a-live/evidence.txt)、[`page-10mb1.html`](../../target/p4-cleanup-a-live/page-10mb1.html)、[`api-10mb1.json`](../../target/p4-cleanup-a-live/api-10mb1.json)、[`page-14mb.html`](../../target/p4-cleanup-a-live/page-14mb.html)、[`no-token.json`](../../target/p4-cleanup-a-live/no-token.json)。

### 7.3 独立边界探针

- 目录：[`target/review-p4-cleanup-a/`](../../target/review-p4-cleanup-a/)。
- `twelveplus.pdf` = 12,582,913 B；`twelveplus.headers/body`：403 JSON；`twelveplus-tokenfirst.headers/body`：同样 403 JSON（token 字段在前）。
- `twelveplus-header.headers`：302 `/files`；跟随后的 [`files-after.body`](../../target/review-p4-cleanup-a/files-after.body) 含冻结文案；库行 6452 为 OVERSIZE。
- `eleven.pdf` = 11,534,336 B：413 HTML + OVERSIZE（库行 6451）。
- `thirteenplus.pdf` = 13,631,489 B：413 HTML（guard）。
- `twelve.pdf` = 12,582,912 B：413 HTML + OVERSIZE（库行 6455）。
- 匿名页面 10 MB+1：403 JSON（[`anon10.headers`](../../target/review-p4-cleanup-a/anon10.headers)、[`anon10.body`](../../target/review-p4-cleanup-a/anon10.body)）；匿名 API 14 MB：401 JSON（[`anonapi.body`](../../target/review-p4-cleanup-a/anonapi.body)）。
- 库快照：[`audit-6450-6454.txt`](../../target/review-p4-cleanup-a/audit-6450-6454.txt)。

### 7.4 静态检查

| 命令 | 结果 |
|---|---|
| `git diff HEAD^ HEAD -- src/main/java/com/sfs/service/FileService.java src/main/java/com/sfs/storage/ContentTypeDetector.java db pom.xml` | 空 |
| `git diff --ignore-space-at-eol HEAD^ HEAD -- src/main/java/com/sfs/controller/AppErrorController.java` | 空 |
| `git diff --ignore-cr-at-eol HEAD^ HEAD -- src/main/java/com/sfs/controller/AppErrorController.java` | 空 |
| `git diff --name-status HEAD^ HEAD` | `src/main` 仅 5 个文件；`src/test` 仅新增 `UploadSizeGuardAcceptanceTest.java`；其余为文档/台账 |
| 父/HEAD `AppErrorController` CR 计数 | 0 / 160；工作区 160 |
| `git diff HEAD^ HEAD -- src/main/java/com/sfs/config/SecurityConfig.java` | 仅 import、2 个方法参数、1 个新增 `addFilterBefore`（guard）；另一条 ApiAuthenticationFilter 为既有；CSRF 配置未动 |

### 7.5 库审计样本

```text
6450  system                  ACCESS_DENIED  USER  DENIED  CSRF      127.0.0.1
6451  cleanup_a_1795766197    FILE_UPLOAD    FILE  DENIED  OVERSIZE  127.0.0.1   ← 11 MB
6452  cleanup_a_1795766197    FILE_UPLOAD    FILE  DENIED  OVERSIZE  127.0.0.1   ← 12 MB+1 header
6453  cleanup_a_1795766197    ACCESS_DENIED  USER  DENIED  CSRF      127.0.0.1   ← 12 MB+1 隐藏域
6454  cleanup_a_1795766197    FILE_UPLOAD    FILE  SUCCESS NULL      127.0.0.1   ← 小文件对照
6455  cleanup_a_1795766197    FILE_UPLOAD    FILE  DENIED  OVERSIZE  127.0.0.1   ← 恰好 12 MB
```

---

## 8. 复核签字（人工，留空）

> 本节不预勾选、不代签。审计表 §二/§五 同样保持空白；签字人应自行填写结论、日期，并逐字引用授权原话。

| 项 | 内容 |
|---|---|
| 复核结论 | ☐ 同意合入　☐ 打回　☐ 证据不足 |
| 签字人 | |
| 日期 | |
| 授权原话 | |

### 8.1 回执说明

按流程，本文档经人确认后才生成【复核回执】；本文件不是回执，也不包含任何代签或“用户授权已签”的记录。

### 8.2 复核决定记录（2026-11-27，非签字）

用户于 2026-11-27 16:11 原话“返工吧”，确认按 F1 返工。已生成 `target/P4-cleanup-A-复核回执.txt`（结论：打回；不代签；签字栏仍空）。§8 签字栏与审计表 §二/§五 保持空白；返工后重新复核再签。
