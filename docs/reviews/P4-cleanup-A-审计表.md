# P4-cleanup-A 浏览器超限 413 与 413 审计表（人工签字）

> **审计对象**：本卡施工提交（`fix: P4-cleanup-A 浏览器超限 413 与审计`，提交号见 `git log -1`）。
> **依据**：[10-spec](../10-spec.md) §3.2（错误体）、§6.4（CSRF）、§6.7.7（上传上限与 413 审计）、R-09/R-10；[CR-003](../changes/CR-003-CSRF先手超限.md)；[20-eval TC-R09](../20-eval-cases.md)；[P4-⑦-fix 复核](../reviews/P4-7-fix-复核.md) L1/L2/L5。
> **为什么必须你签**：本卡第一次在“浏览器表单 + multipart `_csrf`”这条真实路径上改变 413 的响应形态，并新增安全链过滤器；容器上限是否只服务于 CSRF、业务上限是否仍为 10 MB、413 是否留下 `OVERSIZE` 审计、无 token 是否仍 403，必须人工复核。AI 只做施工与技术自测，**不构成审批**。
> **日期**：2026-11-26（初版）／2026-11-27（F1 返工更正、复核签字）
> **说明**：本表由施工窗口建壳；§二 逐项结论与 §五 签字栏由复核窗口填写。
> **复核签字记录（2026-11-27）**：§二 14 项与 §5.1 已由复核窗口填写；§五 已按用户授权原话「签字 过」代录；逐项证据与遗留见 [P4-cleanup-A-复核-返工.md](P4-cleanup-A-复核-返工.md)。

---

## 一、审计路线（按这个顺序）

在工程根目录打开 PowerShell：

```powershell
# 1) 决策与参数：容器 12/13 MB、业务上限仍 10 MB、guard 阈值 = 容器 max-file-size
Get-Content .\docs\changes\CR-003-CSRF先手超限.md
Get-Content .\src\main\resources\application.yml

# 2) 安全链：guard 只新增一个 addFilterBefore，CSRF 开关/仓库/授权规则未动
Get-Content .\src\main\java\com\sfs\security\UploadSizeGuardFilter.java
Get-Content .\src\main\java\com\sfs\config\SecurityConfig.java

# 3) 页面 413 与容器 413 审计；断言业务上限未被改
Get-Content .\src\main\java\com\sfs\controller\PageController.java
Get-Content .\src\main\java\com\sfs\service\FileService.java

# 4) L5：AppErrorController 的 ignore-eol diff 必须为空
git diff --ignore-space-at-eol -- .\src\main\java\com\sfs\controller\AppErrorController.java

# 5) 新增测试与全量回归
Get-Content .\src\test\java\com\sfs\acceptance\UploadSizeGuardAcceptanceTest.java
.\tools\mvn.cmd -q test

# 6) 真实容器（MockMvc 不执行容器 multipart 上限）
bash .\target\p4-cleanup-a-live-rework.sh
```

静态检查（期望为 0 / 空）：

```powershell
git diff --name-status
git diff -- .\src\main\java\com\sfs\service\FileService.java `
  .\src\main\java\com\sfs\storage\ContentTypeDetector.java `
  .\db .\pom.xml
git diff --stat -- .\src\test
```

查库（`OVERSIZE` 行的 actor/资源/结果）：

```sql
SELECT actor_name, action, resource_type, result, reason_code, source_ip
FROM audit_logs
WHERE action='FILE_UPLOAD' AND result='DENIED' AND reason_code='OVERSIZE'
ORDER BY id DESC LIMIT 8;
```

---

## 二、验收判定（复核窗口逐项填 ☐ / ✅ / ❌ / ⚠️）

| # | 判定项 | 期望 | 结论 | 证据（复核窗口填写） |
|---|---|---|---|---|
| 1 | CR-003 | 记录“容器 10→12 / 11→13、业务仍 10、guard 兜 `Content-Length > 容器 max-file-size(12 MB)`”的决策与理由；说明为何 Content-Length 无法精确抓 10 MB+1；记录 2026-11-27 F1 返工更正（原 >13 MB 造成 12–13 MB 死区） | ✅ | CR-003 记录 12/13 MB 与业务 10 MB、guard 取 max-file-size、2026-11-27 死区更正；见 CR-003:20-23,31-39 |
| 2 | 容器参数 | `max-file-size: 12MB`、`max-request-size: 13MB`；注释写明“容器上限仅用于让 CSRF 读取 token，业务判定见 FileService” | ✅ | application.yml:69-70 仍 12MB/13MB；:64 注释写明容器上限只服务 CSRF，业务判定在 FileService |
| 3 | guard 行为 | 仅 `multipart/form-data`：`Content-Length > 12 MB` → 拦截；**无 `Content-Length` 的 chunked → 同样拦截**；按 `Accept` 返回 HTML/JSON；仅已登录；写 `FILE_UPLOAD/DENIED/OVERSIZE` | ✅ | UploadSizeGuardFilter.java:49,62-78,80-91,106-120；CL>12MB 或 chunked → 413；真实 10MB+1/12MB+1/14MB/chunked 均验 |
| 4 | 安全链接线 | `SecurityConfig` 只新增 `addFilterBefore(guard, CsrfFilter.class)`；CSRF 开关、token 仓库、header/参数名、授权规则 0 改动 | ✅ | SecurityConfig.java:60-63,81 保留 token 仓库/header/参数；:97 ApiAuthenticationFilter、:102 guard；无 disable/ignoring；授权规则未动 |
| 5 | 页面 413 | 浏览器式 `Accept` + multipart `_csrf` 的 `10 MB + 1` → **413 HTML** + “文件超过 10 MB 限制”；不再出现 CSRF 403 JSON；`FileService` 的 OVERSIZE 审计存在 | ✅ | 真实容器 10MB+1 → 413 text/html + “文件超过 10 MB 限制”；FileService OVERSIZE（复跑用户 6 条中含此请求） |
| 6 | guard 早拒绝（F1） | 浏览器式 **`12,582,913 B`（12 MB+1）** → **413 HTML**（不是 CSRF 403 JSON）；14 MB → 413 HTML；两者均未进入 multipart 解析/业务逻辑；审计 OVERSIZE | ✅ | 探针 A/B 12,582,913 B → 413 HTML、各 1 条 OVERSIZE（7001/7002）、无对象；14MB → 413 HTML；均在解析前 |
| 7 | 容器级 413 审计 | `uploadTooLarge` 补 `FILE_UPLOAD/DENIED/OVERSIZE`；页面文案不变；在 guard 生效后该方法为 defense-in-depth | ✅ | PageController.java:477-493 仍写 OVERSIZE 后 302 /files；d8a0515 仅注释；guard 后不可达，直测转 P4-cleanup-B |
| 8 | API 不受影响 | `Accept: */*` 的 `10 MB + 1` → **413 JSON** 原样：`{"code":"PAYLOAD_TOO_LARGE","message":"文件超过 10 MB 限制"}` | ✅ | 探针 E：Accept */* + 10MB+1 → 413 application/json；精确体 code=PAYLOAD_TOO_LARGE、message=文件超过 10 MB 限制；audit 7005 |
| 9 | CSRF 未削弱 | 已登录、无 `_csrf` 的 **≤12 MB** 页面表单仍 **403 JSON**；12 MB+1 由 guard 413 先拒（仅拒绝、无状态变更）；匿名请求仍走安全链的 401/302；未关闭或放宽 CSRF | ✅ | 探针 C 已登录无 _csrf 10MB+1 → 403 JSON（7003 CSRF）；D 同条件 12MB+1 → 413（7004，仅拒绝无状态变更）；配置 0 改动 |
| 10 | 业务上限未动 | `FileService.MAX_FILE_SIZE` 仍为 `10L * 1024 * 1024`；`content.length > MAX_FILE_SIZE` 分支、413 文案、审计 0 改动；`ContentTypeDetector` 0 diff | ✅ | FileService.java:45 10L*1024*1024；:111-113 超限 OVERSIZE + payloadTooLarge；FileService/ContentTypeDetector 0 diff |
| 11 | L5 换行符 | `AppErrorController` 工作区为 CRLF；`git diff --ignore-space-at-eol` 为空（无功能差异） | ✅ | ignore-space-at-eol 815f989..06adcf5 与 06adcf5..d8a0515 均空；raw 160/160 全 CRLF；CR 计数 0→160→160 |
| 12 | 自动测试 | 新增 **4/4** 绿；全量 **60 绿 / 0 error / 0 skipped**（56 + 4）；现有 56 条断言 0 改动 | ✅ | 全量 60/0/0/0（56+4）；定向 4/0/0/0；12MB+1 用例去 .with(csrf()) 后仍 4/4；现有 56 条 0 改动 |
| 13 | 改动面 | `src/main` 只改 `application.yml`、`SecurityConfig`、`PageController`，新增 `UploadSizeGuardFilter`；`AppErrorController` 0 diff；`db/**`、`pom.xml`、`FileService`、`ContentTypeDetector` 0 diff | ✅ | src/main 4 文件：application.yml、SecurityConfig、PageController、UploadSizeGuardFilter；AppErrorController/FileService/ContentTypeDetector/db/pom 0 diff |
| 14 | 真实 HTTP | 浏览器 10 MB+1 → 413 HTML；**12,582,913 B → 413 HTML 且无 CSRF JSON**；14 MB → 413 HTML；chunked → 413 HTML；API 10 MB+1 → 413 JSON；已登录、无 `_csrf` 的 10 MB+1 → 403；审计行含真实 actor/资源/结果 | ✅ | 施工脚本 24 PASS；独立探针 22 PASS；10MB+1 HTML、12,582,913B HTML、14MB、chunked、API JSON、无 _csrf 403、header token；审计 6780-6787、6992-6999、7000-7005 |

---

## 三、施工侧自测（供复核引用）

### 3.1 自动测试

| 命令 | 结果 |
|---|---|
| `source target/test-env.sh && ./tools/mvn -q -Dtest=UploadSizeGuardAcceptanceTest test` | `Tests run: 4, Failures: 0, Errors: 0, Skipped: 0` |
| `source target/test-env.sh && ./tools/mvn test` | **60/60 绿 / 0 error / 0 skipped**（56 原有 + 4 新增）；退出码 0 |

4 条新测试分别覆盖：浏览器式 `Accept` + multipart `_csrf` 的 10 MB+1 → 413 HTML + `OVERSIZE` 审计；**浏览器式 12,582,913 B（12 MB+1）→ 413 HTML + `OVERSIZE`（F1 回归）**；14 MB 原始 multipart → guard 413 HTML；API `*/*` 的 10 MB+1 → 413 JSON 精确体。

### 3.2 静态检查

| 命令 | 结果 |
|---|---|
| `git diff --name-status` | `application.yml`、`SecurityConfig`、`PageController` 修改；新增 `UploadSizeGuardFilter`；测试/文档/台账另有改动 |
| `git diff --ignore-space-at-eol -- AppErrorController.java` | 空（工作区 CRLF，无功能差异） |
| `git diff -- FileService.java ContentTypeDetector.java db pom.xml` | 空 |
| `git diff --stat -- src/test` | 仅 `UploadSizeGuardAcceptanceTest.java` 增加 1 条测试与 helper |
| `git diff --check` | 无空白错误 |

### 3.3 真实 HTTP（jar 启动于 `127.0.0.1:18084`，脚本 `target/p4-cleanup-a-live-rework.sh`）

```text
RESULT: PASS=24 FAIL=0 NOTE=0
PASS  register 201
PASS  login 200
PASS  page-10mb1 status 413
PASS  page-10mb1 content-type text/html;charset=UTF-8
PASS  page-10mb1 page has frozen 413 sentence
PASS  page-10mb1 no CSRF JSON
PASS  page-12mb1 status 413
PASS  page-12mb1 content-type text/html;charset=UTF-8
PASS  page-12mb1 page has frozen 413 sentence
PASS  page-12mb1 no CSRF JSON
PASS  page-14mb status 413
PASS  page-14mb content-type text/html;charset=UTF-8
PASS  page-14mb page has frozen 413 sentence
PASS  page-14mb no CSRF JSON
PASS  API 10MB+1 status 413
PASS  API 10MB+1 content-type application/json;charset=UTF-8
PASS  API 10MB+1 body is frozen JSON
PASS  chunked multipart status 413
PASS  chunked multipart content-type text/html;charset=UTF-8
PASS  chunked no CSRF JSON
PASS  no-token page upload still 403
PASS  no-token response is frozen 403 JSON
PASS  header-token 10MB+1 status 413
PASS  header-token 10MB+1 content-type text/html;charset=UTF-8
```

请求侧证据：`12mb1` 请求带 `Content-Length`（文件 12,582,913 B + multipart 边界 > 12 MB），`chunked` 请求仅带 `Transfer-Encoding: chunked`、无 `Content-Length`（`page-chunked.verbose` 已留档）。

### 3.4 真实库审计抽检

```text
actor_name             action       resource_type  result  reason_code  count
cleanup_a_1795768390   FILE_UPLOAD  FILE           DENIED  OVERSIZE     6
cleanup_a_1795768390   ACCESS_DENIED USER          DENIED  CSRF         1
```

6 条 OVERSIZE 分别对应：页面 10 MB+1（FileService）、**页面 12 MB+1（guard）**、页面 14 MB（guard）、API 10 MB+1（FileService）、chunked（guard）、页面 header-token 10 MB+1（FileService）。CSRF 1 条来自“无 token”负向用例，证明 CSRF 语义未变。

---

## 四、范围说明与已知偏差（请复核确认）

### 4.1 本期改动

| 文件 | 改动 | 说明 |
|---|---|---|
| `docs/changes/CR-003-CSRF先手超限.md` | 新增／返工重写 | 决策、行为口径、F1 更正、chunked 理由、影响、回滚 |
| `src/main/resources/application.yml` | `10MB/11MB → 12MB/13MB` | 只为让 CSRF 读完 multipart token；业务判定仍 10 MB；注释禁止再抬高 guard |
| `src/main/java/com/sfs/security/UploadSizeGuardFilter.java` | 新增 | `Content-Length > 12 MB` 或无 `Content-Length` 的 multipart 早拒绝；已登录；HTML/JSON；OVERSIZE 审计 |
| `src/main/java/com/sfs/config/SecurityConfig.java` | 一个 `addFilterBefore` + 注释 | 未改 CSRF/授权语义 |
| `src/main/java/com/sfs/controller/PageController.java` | 应用层 413 → 413 HTML；`uploadTooLarge` 审计（原提交）＋ 本次仅注释 | 文案不变；`uploadTooLarge` 在 guard 之后为 defense-in-depth |
| `src/main/java/com/sfs/controller/AppErrorController.java` | 仅 CRLF | ignore-eol diff 为空 |
| `src/test/java/com/sfs/acceptance/UploadSizeGuardAcceptanceTest.java` | 新增 4 条 | 现有断言 0 改动 |

### 4.2 已知偏差（施工侧主动披露）

1. **`PageController.upload` 的 413 由 302 flash 改为 413 HTML**：卡面允许清单只写“uploadTooLarge 写 audit”，但若不在应用层 413 处返回 413 页面，浏览器 `10 MB + 1` 仍是 302，无法满足“页面 413”的验收。改动只针对 `status == 413`，文案仍取 `failure.error().message()`，其他 `ApiException`（400/403/404）保持原来的 flash 重定向。
2. **`uploadTooLarge` 仍保持 302 + flash**：guard 上线后，CL > 12 MB 的请求在解析前就被 413，`uploadTooLarge` 只在容器/配置变化时兜底；本卡只补审计，未改状态/文案。
3. **10-spec 编号**：卡面写“§6.3（CSRF）”，文档实际 §6.3=会话、§6.4=CSRF；备注落在 §6.4，上传上限与审计落在 §6.7.7。
4. **guard 的 HTML 页为本地镜像**：为避免 `security` 包反向依赖 `controller` 包，guard 内保留一份与 `AppErrorController` 同结构的独立错误页；文案仍来自 `ApiErrors.PAYLOAD_TOO_LARGE`，动态值 HTML 转义。
5. **10–12 MB 的 multipart 可能短暂落 `tmp/`**：`file-size-threshold: 10MB` 未改（不在允许清单），请求结束即删，最终对象只在业务通过后加密落盘。
6. **`10-spec` §7.2 同步**：该节 YAML 片段仍写 `10MB/11MB` 会与当前配置矛盾，已同步为 `12MB/13MB` 并注明容器上限；这属于“上传上限”同源参数，不是行为口径变化。
7. **`files.html` 注释未改**：模板注释仍提到 `max-file-size（10MB）`；`files.html` 不在本卡允许清单，未动。用户可见文案“单文件 ≤ 10 MB”仍正确，当前生效的容器值以 `application.yml` 为准；建议后续文档/展示卡同步该注释。
8. **MockMvc 不执行容器上限**：`12,582,913 B` 用例以显式 `Content-Length` 走 guard，真实“浏览器隐藏域 + 容器解析”路径由 3.3 的真实 HTTP 证明；两条证据合起来才闭环 F1。
9. **chunked 明确拒绝**：无 `Content-Length` 的 multipart 无法在执行前判断大小，按 CR-003 选择“不解析、直接 413 + OVERSIZE”，避免把解析成本留给容器；理由已写入 CR。

### 4.3 明确未改

- CSRF 开关/语义、token 仓库、header/参数名、403 文案；
- `FileService.MAX_FILE_SIZE`、10 MB 判定顺序、`ContentTypeDetector`；
- `db/**`、`pom.xml`、现有 56 条测试断言。

---

## 五、复核签字（授权代录）

| 项 | 内容 |
|---|---|
| 复核结论 | ☑ 通过　☐ 打回　☐ 证据不足 |
| 签字人 | Daybreak（授权代录） |
| 日期 | 2026-11-27 |
| 授权原话 | 签字 过 |
| 回执路径 | `target/P4-cleanup-A-复核回执.txt`（已生成） |

> 本栏按用户 2026-11-27 原话“签字 过”授权代录；技术复核由 AI 完成，签字归属用户。全部遗留见 [P4-cleanup-A-复核-返工.md](P4-cleanup-A-复核-返工.md) §6.2 与回执。

### 5.1 【增加可靠的测试点】（复核窗口填，≤8 条）

1. **真实容器双通道 F1**：`12,582,913 B` 分别用隐藏域 `_csrf` 与 `X-CSRF-TOKEN` header，断言 `413 text/html`、含冻结文案、无 `"code":"FORBIDDEN"`、每请求恰好 1 条 `FILE_UPLOAD/FILE/DENIED/OVERSIZE`、`files`/`storage/objects` 为 0。
2. **无 token 边界矩阵**：已登录但无 `_csrf` 时，`10 MB+1` → `403 JSON` + CSRF 审计；`12 MB+1` → `413 HTML` + OVERSIZE；已登录 `14 MB` → `413`；三者均断言无对象、无状态变更。匿名只断言“被拒绝且无对象”，不预设 401/302/413。
3. **尺寸矩阵**：`10 MB` 精确边界（合法 PDF）→ 通过并落对象；`10 MB+1` 且总长 ≤12 MB → FileService 413 + OVERSIZE；`12 MB`（总长 >12 MB）→ guard 413；`12 MB+1` → guard 413；`14 MB` → guard 413；chunked → 413。
4. **MockMvc 变异敏感测试**：`12 MB+1` 用例已去掉 `.with(csrf())`；在 P4-cleanup-B 增加“guard 阈值改成 13 MB 时用例必须失败”的变异测试。
5. **`uploadTooLarge` 纵深防御直测**：直接触发 `MaxUploadSizeExceededException`，断言 `FILE_UPLOAD/DENIED/OVERSIZE` 恰好 1 条、页面文案不变、302/HTML 正确；再断言 guard 已拒绝请求不会双写。本卡转 P4-cleanup-B。
6. **审计唯一性与字段**：同一拒绝请求断言 action=`FILE_UPLOAD`、resource_type=`FILE`、result=`DENIED`、reason_code=`OVERSIZE`、actor 精确、source_ip 合规、无重复；CSRF 拒绝单独为 `ACCESS_DENIED/USER/DENIED/CSRF`。
7. **静态契约 CI**：断言 `FileService.MAX_FILE_SIZE == 10 MB`、`application.yml` 的 `max-file-size: 12MB`/`max-request-size: 13MB`、guard 常量 `== 12 MB`、`addFilterBefore(guard, CsrfFilter.class)` 存在、CSRF 仓库/header/参数名未变、`AppErrorController` 的 ignore-eol diff 为空、`src/main` 改动在白名单内。
8. **HTTP 边缘与安全头**：chunked、`Expect: 100-continue`、`Accept: text/html` vs `*/*`、缺失/畸形 boundary、无 `Content-Length`；断言 413 HTML/JSON 正确、CSP/X-Frame-Options/Referrer-Policy/Permissions-Policy 存在、无堆栈/路径泄漏、无对象落盘。
