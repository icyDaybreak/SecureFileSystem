# P4-cleanup-A 浏览器超限 413 与 413 审计表（人工签字）

> **审计对象**：本卡施工提交（`fix: P4-cleanup-A 浏览器超限 413 与审计`，提交号见 `git log -1`）。
> **依据**：[10-spec](../10-spec.md) §3.2（错误体）、§6.4（CSRF）、§6.7.7（上传上限与 413 审计）、R-09/R-10；[CR-003](../changes/CR-003-CSRF先手超限.md)；[20-eval TC-R09](../20-eval-cases.md)；[P4-⑦-fix 复核](../reviews/P4-7-fix-复核.md) L1/L2/L5。
> **为什么必须你签**：本卡第一次在“浏览器表单 + multipart `_csrf`”这条真实路径上改变 413 的响应形态，并新增安全链过滤器；容器上限是否只服务于 CSRF、业务上限是否仍为 10 MB、413 是否留下 `OVERSIZE` 审计、无 token 是否仍 403，必须人工复核。AI 只做施工与技术自测，**不构成审批**。
> **日期**：2026-11-26
> **说明**：本表由施工窗口建壳；§二 逐项结论与 §五 签字栏由复核窗口填写，施工侧不代签、不写“通过”。

---

## 一、审计路线（按这个顺序）

在工程根目录打开 PowerShell：

```powershell
# 1) 决策与参数：容器 12/13 MB、业务上限仍 10 MB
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
bash .\target\p4-cleanup-a-live.sh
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
ORDER BY id DESC LIMIT 5;
```

---

## 二、验收判定（复核窗口逐项填 ☐ / ✅ / ❌ / ⚠️）

| # | 判定项 | 期望 | 结论 | 证据（复核窗口填写） |
|---|---|---|---|---|
| 1 | CR-003 | 记录“容器 10→12 / 11→13、业务仍 10、guard 只兜 >13 MB”的决策与理由；说明为何 Content-Length 无法精确抓 10 MB+1 | ☐ | |
| 2 | 容器参数 | `max-file-size: 12MB`、`max-request-size: 13MB`；注释写明“容器上限仅用于让 CSRF 读取 token，业务判定见 FileService” | ☐ | |
| 3 | guard 行为 | 仅 `multipart/form-data` 且 `Content-Length > 13 MB` 拦截；按 `Accept` 返回 HTML/JSON；仅已登录；写 `FILE_UPLOAD/DENIED/OVERSIZE` | ☐ | |
| 4 | 安全链接线 | `SecurityConfig` 只新增 `addFilterBefore(guard, CsrfFilter.class)`；CSRF 开关、token 仓库、header/参数名、授权规则 0 改动 | ☐ | |
| 5 | 页面 413 | 浏览器式 `Accept` + multipart `_csrf` 的 `10 MB + 1` → **413 HTML** + “文件超过 10 MB 限制”；不再出现 CSRF 403 JSON；`FileService` 的 OVERSIZE 审计存在 | ☐ | |
| 6 | guard 早拒绝 | 浏览器式 `14 MB` → **413 HTML** + 同一句；请求未进入 multipart 解析/业务逻辑；审计 OVERSIZE | ☐ | |
| 7 | 容器级 413 审计 | `uploadTooLarge`（12–13 MB）补 `FILE_UPLOAD/DENIED/OVERSIZE`；页面文案不变 | ☐ | |
| 8 | API 不受影响 | `Accept: */*` 的 `10 MB + 1` → **413 JSON** 原样：`{"code":"PAYLOAD_TOO_LARGE","message":"文件超过 10 MB 限制"}` | ☐ | |
| 9 | CSRF 未削弱 | 无 `_csrf` 的页面表单仍 **403 JSON**；匿名请求仍走安全链的 401/302；未关闭或放宽 CSRF | ☐ | |
| 10 | 业务上限未动 | `FileService.MAX_FILE_SIZE` 仍为 `10L * 1024 * 1024`；`content.length > MAX_FILE_SIZE` 分支、413 文案、审计 0 改动；`ContentTypeDetector` 0 diff | ☐ | |
| 11 | L5 换行符 | `AppErrorController` 工作区为 CRLF；`git diff --ignore-space-at-eol` 为空（无功能差异） | ☐ | |
| 12 | 自动测试 | 新增 3/3 绿；全量 **59 绿 / 0 error / 0 skipped**（56 + 3）；现有 56 条断言 0 改动 | ☐ | |
| 13 | 改动面 | `src/main` 只改 `application.yml`、`SecurityConfig`、`PageController`、`AppErrorController`，新增 `UploadSizeGuardFilter`；`db/**`、`pom.xml`、`FileService`、`ContentTypeDetector` 0 diff | ☐ | |
| 14 | 真实 HTTP | 浏览器 10 MB+1 → 413 HTML；14 MB → 413 HTML；API 10 MB+1 → 413 JSON；无 token → 403；审计行含真实 actor/资源/结果 | ☐ | |

---

## 三、施工侧自测（供复核引用）

### 3.1 自动测试

| 命令 | 结果 |
|---|---|
| `source target/test-env.sh && ./tools/mvn -q -Dtest=UploadSizeGuardAcceptanceTest test` | `Tests run: 3, Failures: 0, Errors: 0, Skipped: 0` |
| `source target/test-env.sh && ./tools/mvn -q test` | **59/59 绿 / 0 error / 0 skipped**（56 原有 + 3 新增）；退出码 0 |

3 条新测试分别覆盖：浏览器式 `Accept` + multipart `_csrf` 的 10 MB+1 → 413 HTML + `OVERSIZE` 审计；14 MB 原始 multipart → guard 413 HTML；API `*/*` 的 10 MB+1 → 413 JSON 精确体。

### 3.2 静态检查

| 命令 | 结果 |
|---|---|
| `git diff --name-status` | `application.yml`、`SecurityConfig`、`PageController`、`AppErrorController` 修改；新增 `UploadSizeGuardFilter`、`UploadSizeGuardAcceptanceTest`；另有文档/台账/审计表 |
| `git diff --ignore-space-at-eol -- AppErrorController.java` | 空 |
| `git diff -- FileService.java ContentTypeDetector.java db pom.xml` | 空 |
| `git diff --stat -- src/test` | 仅新增 `UploadSizeGuardAcceptanceTest.java` |
| `git diff --check` | 无空白错误 |

### 3.3 真实 HTTP（jar 启动于 `127.0.0.1:18084`，脚本 `target/p4-cleanup-a-live.sh`）

```text
RESULT: PASS=14 FAIL=0 NOTE=0
PASS  register 201
PASS  login 200
PASS  browser 10MB+1 status 413
PASS  browser 10MB+1 content-type text/html;charset=UTF-8
PASS  browser 10MB+1 page has frozen 413 sentence
PASS  browser 10MB+1 no CSRF JSON
PASS  API 10MB+1 status 413
PASS  API 10MB+1 content-type application/json;charset=UTF-8
PASS  API 10MB+1 body is frozen JSON
PASS  browser 14MB status 413 (guard)
PASS  browser 14MB content-type text/html;charset=UTF-8
PASS  browser 14MB page has frozen 413 sentence
PASS  no-token page upload still 403
PASS  no-token response is frozen 403 JSON
```

### 3.4 真实库审计抽检

```text
actor_name               action       resource_type  result  reason_code  source_ip
cleanup_a_1795700459     FILE_UPLOAD  FILE           DENIED  OVERSIZE     127.0.0.1   ← 浏览器 10MB+1（FileService）
cleanup_a_1795700459     FILE_UPLOAD  FILE           DENIED  OVERSIZE     127.0.0.1   ← API 10MB+1（FileService）
cleanup_a_1795700459     FILE_UPLOAD  FILE           DENIED  OVERSIZE     127.0.0.1   ← 浏览器 14MB（guard）
```

---

## 四、范围说明与已知偏差（请复核确认）

### 4.1 本期改动

| 文件 | 改动 | 说明 |
|---|---|---|
| `docs/changes/CR-003-CSRF先手超限.md` | 新增 | 决策、行为口径、影响、回滚 |
| `src/main/resources/application.yml` | `10MB/11MB → 12MB/13MB` | 只为让 CSRF 读完 multipart token；业务判定仍 10 MB |
| `src/main/java/com/sfs/security/UploadSizeGuardFilter.java` | 新增 | >13 MB 早拒绝；已登录；HTML/JSON；OVERSIZE 审计 |
| `src/main/java/com/sfs/config/SecurityConfig.java` | 新增一个 `addFilterBefore` 与两个方法参数 | 未改 CSRF/授权语义 |
| `src/main/java/com/sfs/controller/PageController.java` | 应用层 413 → 413 HTML；`uploadTooLarge` 补审计 | 文案不变；重定向仅保留给 12–13 MB 容器路径 |
| `src/main/java/com/sfs/controller/AppErrorController.java` | 仅 CRLF | ignore-eol diff 为空 |
| `src/test/java/com/sfs/acceptance/UploadSizeGuardAcceptanceTest.java` | 新增 3 条 | 现有断言 0 改动 |

### 4.2 已知偏差（施工侧主动披露）

1. **`PageController.upload` 的 413 由 302 flash 改为 413 HTML**：卡面允许清单只写“uploadTooLarge 写 audit”，但若不在应用层 413 处返回 413 页面，浏览器 `10 MB + 1` 仍是 302，无法满足“页面 413”的验收。改动只针对 `status == 413`，文案仍取 `failure.error().message()`，其他 `ApiException`（400/403/404）保持原来的 flash 重定向。
2. **`uploadTooLarge` 仍保持 302 + flash**：12–13 MB 的容器级 413 是 P4-⑦-fix 已验收行为，本卡只补审计，未改状态/文案。
3. **10-spec 编号**：卡面写“§6.3（CSRF）”，文档实际 §6.3=会话、§6.4=CSRF；备注落在 §6.4，上传上限与审计落在 §6.7.7。
4. **guard 的 HTML 页为本地镜像**：为避免 `security` 包反向依赖 `controller` 包，guard 内保留一份与 `AppErrorController` 同结构的独立错误页；文案仍来自 `ApiErrors.PAYLOAD_TOO_LARGE`，动态值 HTML 转义。
5. **10–12 MB 的 multipart 可能短暂落 `tmp/`**：`file-size-threshold: 10MB` 未改（不在允许清单），请求结束即删，最终对象只在业务通过后加密落盘。
6. **`10-spec` §7.2 同步**：该节 YAML 片段仍写 `10MB/11MB` 会与当前配置矛盾，已同步为 `12MB/13MB` 并注明容器上限；这属于“上传上限”同源参数，不是行为口径变化。
7. **`files.html` 注释未改**：模板注释仍提到 `max-file-size（10MB）`；`files.html` 不在本卡允许清单，未动。用户可见文案“单文件 ≤ 10 MB”仍正确，当前生效的容器值以 `application.yml` 为准；建议后续文档/展示卡同步该注释。

### 4.3 明确未改

- CSRF 开关/语义、token 仓库、header/参数名、403 文案；
- `FileService.MAX_FILE_SIZE`、10 MB 判定顺序、`ContentTypeDetector`；
- `db/**`、`pom.xml`、现有 56 条测试断言。

---

## 五、复核签字（人工）

| 项 | 内容 |
|---|---|
| 复核结论 | ☐ 通过　☐ 打回　☐ 证据不足 |
| 签字人 | |
| 日期 | |
| 授权原话 | |

### 5.1 【增加可靠的测试点】（复核窗口填，≤8 条）

（待复核窗口填写）
