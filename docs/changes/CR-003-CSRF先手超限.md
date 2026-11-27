# CR-003｜CSRF 先手超限：容器上限 12/13 MB + >12 MB 早拒绝 guard

> 模板来源：[变更管理与发布检查单](../templates/变更管理与发布检查单.md)
> 状态：**已采纳**　日期：2026-11-26　更正：2026-11-27　类型：安全链参数 + 早拒绝过滤器（无 DDL、无新依赖）
> 决策依据：[P4-⑦-fix 复核](../reviews/P4-7-fix-复核.md) §6.1 L1 / §6.2 L2 / §6.5 L5；P4-cleanup-A 步骤卡“方案1 已定”；[P4-cleanup-A 复核](P4-cleanup-A-复核.md) F1。

---

## 1. 为什么改（动机）

浏览器上传表单把 `_csrf` 放在 multipart 隐藏域。`CsrfFilter` 读取参数 `_csrf` 时会先让容器解析
multipart；原 `max-file-size: 10MB` 下，`10 MB + 1` 的文件 part 解析失败，token 为空，请求在进入
MVC 前就被判 **403 JSON**（`{"code":"FORBIDDEN","message":"拒绝访问"}`），用户看不到
“文件超过 10 MB 限制”，页面级 413 也没有写 `OVERSIZE` 审计（L1、L2）。

单纯用 `Content-Length` 的 guard 无法准确抓 `10 MB + 1`：multipart 还有 boundary、part 头和
`_csrf` 字段开销，请求长度不能精确反推文件字节数。因此本 CR 采用“抬容器上限让解析完成、业务上限
仍由 `FileService` 判定、guard 兜容器解析不了的请求”的分层方案。

**2026-11-27 更正（F1）**：首版 guard 阈值写成 `>13 MB`（容器 `max-request-size`），而容器
`max-file-size` 是 12 MB，于是 `12 MB + 1 … 13 MB` 成为死区：guard 放行后容器解析到文件 part 时
失败，`CsrfFilter` 拿不到 token，仍返回 403 JSON，且无 `OVERSIZE` 审计。阈值必须对齐
`max-file-size`，见 §2.4。

## 2. 改什么（范围）

### 2.1 行为口径（自本 CR 起唯一生效）

| 请求 | 本 CR 前 | 本 CR 后 |
|---|---|---|
| 浏览器 `POST /files`，`Accept` 含 `text/html`，`10 MB + 1`（CL ≈ 10.49 MB ≤ 12 MB） | CSRF 403 JSON（未进 MVC） | **413 HTML**，含“文件超过 10 MB 限制”，审计 `FILE_UPLOAD/DENIED/OVERSIZE`（`FileService` 判定） |
| 浏览器 `POST /files`，`12 MB + 1`（12,582,913 B，CL ≈ 12.58 MB > 12 MB） | CSRF 403 JSON（12–13 MB 死区），无审计 | **413 HTML**，guard 在解析前拒绝，审计 `FILE_UPLOAD/DENIED/OVERSIZE` |
| 浏览器 `POST /files`，`14 MB` | CSRF 403 JSON 或容器 413 空体 | **413 HTML**，guard 在解析前拒绝，审计同上 |
| 浏览器 `POST /files`，multipart 但无 `Content-Length`（chunked） | 交给解析，可能 token 丢失 → 403 | **413 HTML/JSON**，guard 在解析前明确拒绝 + `OVERSIZE` 审计（理由见 §2.4） |
| API `POST /api/files`，`Accept: */*`，`10 MB + 1` | 413 JSON | **413 JSON 原样不变**（`PAYLOAD_TOO_LARGE` / “文件超过 10 MB 限制”） |
| 已登录、无 `_csrf` 的页面表单（≤12 MB） | 403 JSON | **403 JSON 不变**（CSRF 语义未改）；12 MB+1 由 guard 413 先拒，仅拒绝、无状态变更 |

边界：`Content-Length` 恰好 ≤ 12 MB 的 multipart 一定能被容器解析完，CSRF 能读到 token；文件
part 是否超业务上限仍由 `FileService` 判定（`10 MB + 1` 即走此路）。

### 2.2 具体改动

| 文件 | 改动 |
|---|---|
| `src/main/resources/application.yml` | `max-file-size: 10MB → 12MB`、`max-request-size: 11MB → 13MB`；注释写明“容器上限仅用于让 CSRF 读取 token，业务判定见 FileService”，并注明 guard 阈值 = `max-file-size`，不得再抬高 |
| `src/main/java/com/sfs/security/UploadSizeGuardFilter.java` | 新增；`multipart/form-data` 且 `Content-Length > 12 MB`，或无 `Content-Length`（非已解析请求）→ 413；按 `Accept` 返回 HTML/JSON；仅已登录拦截（匿名交给安全链，保持 401/302）；写 `FILE_UPLOAD/FILE/DENIED/OVERSIZE`。已是 `MultipartHttpServletRequest` 的请求解析已完成，直接放行 |
| `src/main/java/com/sfs/config/SecurityConfig.java` | 仅 `addFilterBefore(new UploadSizeGuardFilter(...), CsrfFilter.class)`；CSRF 开关、token 仓库、授权规则未动 |
| `src/main/java/com/sfs/controller/PageController.java` | 应用层 413（`FileService`）在页面通道返回 **413 HTML**（文案不变，审计已由 `FileService` 写）；`uploadTooLarge` 保留容器级 413 的 `OVERSIZE` 审计，作为过滤器顺序/容器参数变化时的纵深防御 |
| `src/main/java/com/sfs/controller/AppErrorController.java` | **仅换行符还原为 CRLF**（L5）；`git diff --ignore-space-at-eol` 为空，raw diff 仅为 160/160 的 CRLF 变化 |
| `src/test/java/com/sfs/acceptance/UploadSizeGuardAcceptanceTest.java` | 新增 4 条验收测试；现有断言 0 改动 |

### 2.3 编号说明

步骤卡写“§6.3（CSRF）”，但当前 `10-spec.md` 的 **§6.3 是“会话”**、**§6.4 才是“CSRF”**。
本 CR 把 CSRF 备注落在 §6.4，避免把说明写进会话章节；上传上限与 413 审计落在 §6.7.7，
§7.2 的 YAML 片段同步为 12/13 MB（否则规格与 `application.yml` 自相矛盾）。

### 2.4 2026-11-27 返工更正（F1）

复核证据（真实容器，12,582,913 B 文件 + 浏览器 `Accept` + 隐藏域 `_csrf`）：
`403 JSON {"code":"FORBIDDEN","message":"拒绝访问"}`，只有 `ACCESS_DENIED/USER/DENIED/CSRF`
审计，没有 `OVERSIZE`；而 12,582,912 B（恰好 12 MB）能解析并得到 `FileService` 的 413，
14 MB 则被 guard 413。带 `X-CSRF-TOKEN` 头的 12 MB + 1 能走到 `uploadTooLarge`（302 + 审计），
进一步证明失败点是 **CSRF 从 body 读 token 时容器解析失败**。

根因与修正：

1. 容器 `max-file-size` = 12 MB（12,582,912 B），guard 阈值却是 `>13 MB`；`12–13 MB` 请求被放行，
   容器解析中途失败，CSRF 读不到 `_csrf` → 403。**阈值改为 `Content-Length > 12 MB`**
   （= 容器 `max-file-size`）：CL ≤ 12 MB 一定能解析完，CSRF 能拿到 token，再由 `FileService`
   的 10 MB 判定出 413；CL > 12 MB 不解析，直接 413 页面 + `OVERSIZE` 审计。
2. **无 `Content-Length` 的 multipart（chunked）明确拒绝**：没有长度就无法证明容器能在 12 MB
   内解析完；若放行到解析，可能重演“token 丢失 → 403”。代价是不带长度的 HTTP/2 multipart
   也会被拒；主流浏览器表单上传会带 `Content-Length`，实测路径不受影响。CR 以此换取
   “浏览器超限永不落到 CSRF 403”的可证明性。
3. 测试侧注意：MockMvc 不执行容器 `max-file-size`，不能用它复现“解析中途失败”。F1 的权威证据
   是真实容器 HTTP 矩阵（§4）；MockMvc 新增的 12,582,913 B 用例锁定的是 guard 阈值本身
   （12–13 MB 必须由 guard 在解析前 413，而不是落到控制器/CSRF）。

## 3. 影响分析

| 受影响物 | 是否要改 | 说明 |
|---|---|---|
| CSRF 语义 | 否 | 令牌仓库、header/参数名、开关、失败响应全部未动；已登录、无 `_csrf` 的 ≤12 MB 页面仍 403（真实 HTTP 已验）；12 MB+1 由 guard 413 先拒，仅拒绝、无状态变更 |
| `FileService.MAX_FILE_SIZE` | 否 | 仍是 `10L * 1024 * 1024`，业务判定、错误文案、审计分支未改 |
| `ContentTypeDetector` | 否 | 0 diff |
| `db/**`、`pom.xml` | 否 | 无 DDL、无新依赖 |
| 现有测试断言 | 否 | 只新增测试方法；60 = 56 + 4 |
| `uploadTooLarge` | 保留 | 阈值对齐后正常请求在解析前已被 guard 拦截，该分支不再是常规可达路径；保留审计以覆盖过滤器顺序或容器参数变化 |
| 容器临时文件 | 观察项 | `file-size-threshold: 10MB` 未改；10–12 MB 的 part 会在请求期内短暂落到 `tmp/`，请求结束即删，最终对象仍只在业务通过后加密落盘 |

## 4. 验收标准

- [x] 全量 **60 绿 / 0 error / 0 skipped**（56 + 4）。
- [x] 浏览器式 `Accept` + multipart `_csrf` 上传 `10 MB + 1` → **413 HTML**，含“文件超过 10 MB 限制”，无 CSRF JSON。
- [x] 浏览器式 `Accept` + 隐藏域 `_csrf` 上传 `12,582,913 B`（12 MB + 1）→ **413 HTML** + `OVERSIZE`（F1 回归）。
- [x] 浏览器式 14 MB → **413 HTML**，guard 在解析前拒绝。
- [x] 真实容器：12 MB + 1 不再出现 CSRF 403 JSON；chunked multipart 同样 413 + 审计。
- [x] API `Accept: */*` 上传 `10 MB + 1` → **413 JSON** 逐字节不变。
- [x] 413 审计行存在：`actor_name` = 真实用户、`action=FILE_UPLOAD`、`resource_type=FILE`、`result=DENIED`、`reason_code=OVERSIZE`（自动测试 + 真实库查询）。
- [x] 已登录、无 `_csrf` 的 ≤12 MB 页面表单仍 403；12 MB+1 由 guard 413 先拒（仅拒绝、无状态变更）；CSRF 未被削弱。
- [x] `src/main` diff 仅本 CR §2.2 所列文件；`AppErrorController` 的 ignore-eol diff 为空（raw diff 仅为 CRLF）；`db/**`、`pom.xml` 0 diff。

## 5. 回滚方案

1. `application.yml` 两个值恢复 `10MB/11MB`；
2. 删除 `UploadSizeGuardFilter` 及其 `SecurityConfig` 注册；
3. `PageController` 的 413 分支恢复为 flash 重定向并移除 `uploadTooLarge` 审计；
4. `AppErrorController` 保持 CRLF 即可（与功能无关）。

回滚后浏览器 `10 MB + 1` 会重新落回 CSRF 403 JSON（L1 复现），因此回滚必须同时接受该遗留。

## 6. 结论

☑ **已采纳**（2026-11-26，P4-cleanup-A 步骤卡“方案1 已定”；2026-11-27 按 F1 更正）。
容器上限只服务于 CSRF 读取 token，业务上限仍是 10 MB；guard 阈值等于容器 `max-file-size`
（12 MB），只兜“解析不了”的请求，不参与 10 MB 判定。
