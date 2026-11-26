# CR-003｜CSRF 先手超限：容器上限 12/13 MB + >13 MB 早拒绝 guard

> 模板来源：[变更管理与发布检查单](../templates/变更管理与发布检查单.md)
> 状态：**已采纳**　日期：2026-11-26　类型：安全链参数 + 早拒绝过滤器（无 DDL、无新依赖）
> 决策依据：[P4-⑦-fix 复核](../reviews/P4-7-fix-复核.md) §6.1 L1 / §6.2 L2 / §6.5 L5；P4-cleanup-A 步骤卡“方案1 已定”。

---

## 1. 为什么改（动机）

浏览器上传表单把 `_csrf` 放在 multipart 隐藏域。`CsrfFilter` 读取参数 `_csrf` 时会先让容器解析
multipart；原 `max-file-size: 10MB` 下，`10 MB + 1` 的文件 part 解析失败，token 为空，请求在进入
MVC 前就被判 **403 JSON**（`{"code":"FORBIDDEN","message":"拒绝访问"}`），用户看不到
“文件超过 10 MB 限制”，页面级 413 也没有写 `OVERSIZE` 审计（L1、L2）。

单纯用 `Content-Length` 的 guard 无法准确抓 `10 MB + 1`：multipart 还有 boundary、part 头和
`_csrf` 字段开销，请求长度不能精确反推文件字节数。因此本 CR 采用“抬容器上限让解析完成、业务上限
仍由 `FileService` 判定、guard 只兜 >13 MB”的分层方案。

## 2. 改什么（范围）

### 2.1 行为口径（自本 CR 起唯一生效）

| 请求 | 本 CR 前 | 本 CR 后 |
|---|---|---|
| 浏览器 `POST /files`，`Accept` 含 `text/html`，`10 MB + 1` | CSRF 403 JSON（未进 MVC） | **413 HTML**，含“文件超过 10 MB 限制”，审计 `FILE_UPLOAD/DENIED/OVERSIZE` |
| 浏览器 `POST /files`，`> 13 MB` | CSRF 403 JSON 或容器 413 空体 | **413 HTML**，guard 在解析前拒绝，审计 `FILE_UPLOAD/DENIED/OVERSIZE` |
| 浏览器 `POST /files`，`12 MB + 1 … 13 MB` | 容器 413 → `uploadTooLarge` 302 + 固定文案 | 行为不变；`uploadTooLarge` **新增**同一条 `OVERSIZE` 审计 |
| API `POST /api/files`，`Accept: */*`，`10 MB + 1` | 413 JSON | **413 JSON 原样不变**（`PAYLOAD_TOO_LARGE` / “文件超过 10 MB 限制”） |
| 无 `_csrf` 的页面表单 | 403 JSON | **403 JSON 不变**（CSRF 语义未改） |

### 2.2 具体改动

| 文件 | 改动 |
|---|---|
| `src/main/resources/application.yml` | `max-file-size: 10MB → 12MB`、`max-request-size: 11MB → 13MB`；注释写明“容器上限仅用于让 CSRF 读取 token，业务判定见 FileService” |
| `src/main/java/com/sfs/security/UploadSizeGuardFilter.java` | 新增；`multipart/form-data` 且 `Content-Length > 13 MB` → 413；按 `Accept` 返回 HTML/JSON；仅已登录拦截（匿名交给安全链，保持 401/302）；写 `FILE_UPLOAD/FILE/DENIED/OVERSIZE` |
| `src/main/java/com/sfs/config/SecurityConfig.java` | 仅 `addFilterBefore(new UploadSizeGuardFilter(...), CsrfFilter.class)`；CSRF 开关、token 仓库、授权规则未动 |
| `src/main/java/com/sfs/controller/PageController.java` | 应用层 413（`FileService`）在页面通道返回 **413 HTML**（文案不变，审计已由 `FileService` 写）；`uploadTooLarge` 补容器级 413 的 `OVERSIZE` 审计 |
| `src/main/java/com/sfs/controller/AppErrorController.java` | **仅换行符还原为 CRLF**（L5）；`git diff --ignore-space-at-eol` 为空 |
| `src/test/java/com/sfs/acceptance/UploadSizeGuardAcceptanceTest.java` | 新增 3 条验收测试；现有断言 0 改动 |

### 2.3 编号说明

步骤卡写“§6.3（CSRF）”，但当前 `10-spec.md` 的 **§6.3 是“会话”**、**§6.4 才是“CSRF”**。
本 CR 把 CSRF 备注落在 §6.4，避免把说明写进会话章节；上传上限与 413 审计落在 §6.7.7，
§7.2 的 YAML 片段同步为 12/13 MB（否则规格与 `application.yml` 自相矛盾）。

## 3. 影响分析

| 受影响物 | 是否要改 | 说明 |
|---|---|---|
| CSRF 语义 | 否 | 令牌仓库、header/参数名、开关、失败响应全部未动；无 token 仍 403（真实 HTTP 已验） |
| `FileService.MAX_FILE_SIZE` | 否 | 仍是 `10L * 1024 * 1024`，业务判定、错误文案、审计分支未改 |
| `ContentTypeDetector` | 否 | 0 diff |
| `db/**`、`pom.xml` | 否 | 无 DDL、无新依赖 |
| 现有测试断言 | 否 | 只新增 1 个测试文件；59 = 56 + 3 |
| 容器临时文件 | 观察项 | `file-size-threshold: 10MB` 未改；10–12 MB 的 part 会在请求期内短暂落到 `tmp/`，请求结束即删，最终对象仍只在业务通过后加密落盘 |

## 4. 验收标准

- [x] 全量 **59 绿 / 0 error / 0 skipped**（56 + 3）。
- [x] 浏览器式 `Accept` + multipart `_csrf` 上传 `10 MB + 1` → **413 HTML**，含“文件超过 10 MB 限制”，无 CSRF JSON。
- [x] 浏览器式 14 MB → **413 HTML**，guard 在解析前拒绝。
- [x] API `Accept: */*` 上传 `10 MB + 1` → **413 JSON** 逐字节不变。
- [x] 413 审计行存在：`actor_name` = 真实用户、`action=FILE_UPLOAD`、`resource_type=FILE`、`result=DENIED`、`reason_code=OVERSIZE`（自动测试 + 真实库查询）。
- [x] 无 `_csrf` 的页面表单仍 403；CSRF 未被削弱。
- [x] `src/main` diff 仅本 CR §2.2 所列文件；`AppErrorController` 的 ignore-eol diff 为空；`db/**`、`pom.xml` 0 diff。

## 5. 回滚方案

1. `application.yml` 两个值恢复 `10MB/11MB`；
2. 删除 `UploadSizeGuardFilter` 及其 `SecurityConfig` 注册；
3. `PageController` 的 413 分支恢复为 flash 重定向并移除 `uploadTooLarge` 审计；
4. `AppErrorController` 保持 CRLF 即可（与功能无关）。

回滚后浏览器 `10 MB + 1` 会重新落回 CSRF 403 JSON（L1 复现），因此回滚必须同时接受该遗留。

## 6. 结论

☑ **已采纳**（2026-11-26，P4-cleanup-A 步骤卡“方案1 已定”）。容器上限只服务于 CSRF 读取 token，
业务上限仍是 10 MB；guard 只兜 >13 MB，不参与 10 MB 判定。
