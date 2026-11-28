# P5 缺陷与观察项登记

- 日期：2026-11-28（19:58 登记 D-01；21:30 更新：**D-01 已修并回归，P6-0 闭环**）
- 范围：P5 渗透（S-01…S-13）、NFR-01/02、审计失败注入
- 处置原则：P5 只登记、不改业务代码（缺陷修复由中台另开 fix 卡）

## 一、缺陷

### D-01（中·可用性）认证事件的审计失败不是 fail-open，会把合法登录打成 500 —— **已修（P6-0）**

- 复现：`AuditAuthFailClosedTest`（P5 失败注入）。
  `AuditWriter` 抛 `IllegalStateException` 时，正确口令的 `POST /api/auth/login`
  返回 **500**，而不是 200 + `audit write failed` 告警。
- 机制：`AuthService` 直接注入并调用 `AuditWriter`（`src/main/java/com/sfs/service/AuthService.java:56,236,300,307,313`），
  只有 `AuditService.write` 有 `catch (RuntimeException)` fail-open 包装；
  文件/权限事件的消费方走 `AuditService`，所以不受影响（`AuditFailOpenAcceptanceTest` 证明上传/下载/列表仍 200）。
- 影响：审计库短暂不可用时，登录/改密整体不可用（可用性降级）；
  且审计可用性与认证强耦合，违背 P4-⑤ 记录的 fail-open 取舍。
- 不构成：认证绕过（失败方向是拒绝，不是放行）、信息泄露（500 为冻结 JSON）。
- 建议（fix 卡，P5 不改业务代码）：让 `AuthService` 改走 `AuditService`（或在 `AuthService` 内包一层同样的
  `try/catch RuntimeException`），补一条“登录审计抛异常仍 200”的回归；同步更新本文档与 00-progress §2.4。

#### D-01 闭环记录（P6-0，2026-11-28）

- 修法：**Option A——消灭第二条写入路径**。`AuthService` 的 5 处审计写入（`logout`、`auditSuccess`、
  `auditFailure`、`auditLocked`、`auditPasswordChange`）全部改走 `AuditService.record(...)`（9 参重载），
  删除对 `AuditWriter`/`AuditEvent` 的直接依赖；认证判定逻辑（`authenticate` / `changePassword` 的
  判定、失败计数、锁定、会话失效）**一行未改**。
- 回归：`AuditAuthFailClosedTest` 由“特征化 500”翻转为正向（类名保留，方法名
  `validLoginReturns500WhenAuditWriterThrows` → `validLoginStillSucceedsWhenAuditWriterThrows`）：
  1. 正确口令 + 注入抛异常的 writer → **200** 且日志出现 `audit write failed action=LOGIN_SUCCESS` 告警；
  2. 错口令 5 次 → **401** × 5、第 6 次正确口令 → **429**（锁定状态不被审计故障改写）。
- 红→绿：修复前 2/2 红（`expected:<200> but was:<500>`、`expected:<401> but was:<500>`）；
  修复后定向 8/8、全量 **90/90**（0 failure / 0 error / 0 skipped）。
- 改动面：`src/main` **仅** `AuthService.java` 一处；连带调整 `UsernameTruncationUnitTest` 的构造装配、
  `AuditFailOpenAcceptanceTest` 的类注释、`src/test/resources/P4-cleanup-B-scope-baseline.txt` 里
  `AuthService.java` 的 SHA-256（B-08 范围守卫要求）。
- 证据：`docs/evidence/P6-D01-fix.md`（红/绿日志逐字摘录、告警计数、复算命令）；
  教训见 `docs/evidence/P6-defects-and-lessons.md` 例 1。

### 其他

13 条渗透用例与 NFR 压测未发现其他缺陷：
无认证/授权绕过、无注入、无 XSS 执行、无 CSRF 成功、无越权读写、无上传绕过、
无明文落盘、无完整性漏检、无会话继承、无审计越权/篡改、无限流绕过、无路径穿越、
无密钥/口令泄露。

## 二、观察项（非缺陷，判据措辞/边界差异，供复核确认）

| 编号 | 现象 | 复现 | 影响 | 建议 |
| --- | --- | --- | --- | --- |
| O-01 | 伪造 MIME 的 `forged.pdf`（声明 `image/png`、内容 `%PDF-`）返回 **201**，落库 `mimeType=application/pdf`；TC-S06 文字写的是“伪造 MIME → 400” | `docs/evidence/raw/S-06-upload-matrix.txt` 第 6 行 | 无安全影响：服务端忽略客户端声明，按魔数嗅探，类型白名单未被绕过 | 二选一：① 20-eval 判据改为“以嗅探结果为准，声明头无效”；② 若要求“声明与内容不一致即拒绝”，由中台开 fix 卡在 `FileService` 比较 `getContentType()` 与嗅探值（需改业务代码，P5 不做） |
| O-02 | `.hidden.pdf` 返回 **201**（前导点被 SafeFileName 允许） | 同上，末行 | 无安全影响，不是穿越；仅命名规范问题 | 可选：把“前导点”加入 SafeFileName 禁用规则（fix 卡） |
| O-03 | 含 `/` 的 XSS payload（`<script>alert(1)</script>.txt`）在入口 400，未进入页面渲染路径 | `docs/evidence/raw/S-03-xss.txt` 第 4 行 | 无；S-03 结论仍成立（其余 payload 以字面量显示） | 无需处理 |

## 三、边界与已知限制（引用台账 §2.4，非 P5 新增）

- A7：登录计数/会话登记/节流为单实例内存结构，多实例部署需外置（架构边界，非缺陷）。
- B2：zip 仅校验本地文件头，未解析中央目录（P5 复核后维持“低风险观察”，见审计表）。
- A6：`pom.xml` 的 surefire `forkCount=0` 留待 P7 处理（不属于 P5 允许改动范围）。
