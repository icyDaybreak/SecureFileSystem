# 更新日志（CHANGELOG）

本文件记录每一次版本变化。格式参考 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/)，
版本号遵循语义化版本：`主版本.次版本.修订号`（MAJOR.MINOR.PATCH）。

> 规则：**已发布的版本条目不再修改**，只往上追加。
> 课程交付时，本文件可作为报告 6.5 节的辅助证据。

---

## [1.0.0-rc] - 2026-11-29

### 已完成（P7 交付候选）

- **P7 文档与打包（2026-11-29）**：综合报告 `docs/report/报告.md`（1280 行，10 章 + 附录 A–D；8.5 逐字粘贴 P6 的 55 行达成表，8.6 四例，6.7 用 P6 指标）；根目录 `README.md` 按干净机器步骤写（JDK 21 / Maven 3.9+ / MySQL → `db/00-init.sql` → `V1__create_core_tables.sql` → 4 个环境变量 → `tools\run-dev.cmd` → 8080 登录），实测 0.4 分钟到登录页（22 秒，不含前置安装；NFR-07 在 8.5 仍按 P6 口径记未达成，仅补交付后实测）；`dist/学号_姓名.zip` 153 文件 / 6,885,487 B + `dist/清单.txt` 153 行 sha256（0 mismatch），解压到另一目录后 `tools\run-dev.cmd` 可启动；A6：`forkCount=0` 从 pom properties 迁入 `sandbox` profile，`tools/mvn.cmd`/`tools/mvn` 默认 `-Psandbox` 并在 `.tools` 缺失时回退系统 java/mvn，普通 Maven 不带 profile 全量也 exit 0；L1：新增 `AuditFailOpenLogoutPasswordTest` 2 条（logout/改密注入审计异常仍 302/204、会话失效、日志含 `audit write failed`、0 半截行），变异探针先红 2/2 后绿；全量 **92/92 绿 / 0 error / 0 skipped**；`src/main`、`db` 相对 P6 基线 0 diff；**PPT 不做**（用户 2026-11-28 决定）
- **P6 度量与 D-01 修复（2026-11-28）**：**D-01 已修**——`AuthService` 的登录/失败/锁定/改密/登出 5 处审计由直连 `AuditWriter` 改为走 `AuditService` 的 fail-open 路径，审计库故障时合法登录**不再 500**（200 + `audit write failed action=…` 告警），错口令仍 401×5、第 6 次 429；认证判定逻辑 0 改动，`src/main` 仅此一处；回归 `AuditAuthFailClosedTest` 由“特征化 500”翻转为正向断言，新增 1 条锁定态回归，全量 **90/90 绿 / 0 error / 0 skipped**；**P6 度量**：34 R + 8 NFR + 13 S = 55 行逐条判定（达成 **43** / 部分达成 **10** / 未达成 **2**，未达成均写原因），需求覆盖率 55/55=100%、用例通过率 90/90=100%、缺陷修复 1/1、安全逃逸 0、AI 返工 5 次、阶段人工签字 13 次；产出 `docs/evidence/P6-metrics.md`（每数字带口径/来源/复算命令）、`P6-achievement-table.md`（报告 8.5 可直接粘贴）、`P6-defects-and-lessons.md`（报告 8.6 四例）、`docs/reviews/P6-复核包.md`
- **P5 安全渗透与性能基线（2026-11-28）**：13 条 TC-S01…S13 全部落地 `docs/evidence/S-01.md`…`S-13.md`（攻击命令原文 → 实际响应 → 是否泄露 → 结论）+ `docs/evidence/raw/` 原始输出；**NFR-01** 20 并发 600 s（5 上传 + 5 下载 + 10 浏览）**2965 请求 / 0 失败 / 0 5xx**，p95 上传 210 ms、下载 199 ms、浏览 9 ms；**NFR-02** 列表 p95 6.2 ms（≤800）、登录 146 ms（≤1000）、10 MB 下载 220 ms（≤5 s）；**P5-0 C-fix** 产品默认 `logback-spring.xml` 启动失败脱敏：5 类非法 `SFS_MASTER_KEY` → exit 1、冻结消息 1 次、0 栈帧/0 盘符/0 `jar:nested`/key 0 命中，正常启动结构字段保留，C-1 不回归；**F-5** 二次清理 265 用户/710 文件/12 授权/4882 审计 → 0，对象 461 → 0（回收 ≈2 GB）；**F-6** 8/8 加密测试点映射；**审计失败注入**：非认证事件 fail-open 成立、`REQUIRES_NEW` 拒绝审计先于业务回滚提交，并发现缺陷 **D-01**（认证事件直连 `AuditWriter`，审计故障把合法登录打成 500，已登记不改码）；新增 7 条测试，全量 **89/89 绿 / 0 error / 0 skipped**；产品代码仅改 `logback-spring.xml`
- **P4-cleanup-C 部署态验证（2026-11-27）**：新增 `tools/verify-cleanup-c.sh`、`tools/deploy-c1.sh`、`tools/logback-c1.xml`、`tools/logback-c3.xml`、`tools/c2-browser.js`；**C-1** 部署脚本 + 5 类非法 `SFS_MASTER_KEY` 启动独立 JVM：5/5 `exit 1`、冻结消息恰好 1 次、0 栈帧、0 路径、key 原文 0 命中（部署层日志配置；非容器）；**C-2** Microsoft Edge 158 headless + Playwright CDP，bob 打开 alice 文件 → 403 页 `innerText` 含“文件不存在或无权访问”，无 JSON/storageKey/对象路径，附截图/源码/access log；**C-3** 宿主机 `logs/sfs.log` 1 MB×3 轮转，2475 次请求后 4 文件 19910 行，`storageKey|marker|SFS_MASTER_KEY|口令` 0 命中；产品代码 0 改动，全量 82/82；未覆盖：Docker/容器日志、Chrome（如实登记，不写“已验证”）
- **`tools/plantuml.jar` 移出版本库**（加入 `.gitignore`，约 5.4 MB），渲染命令与下载地址保留在 `docs/uml/README.md`
- 新增 **第 6 张 UML 图**：分层架构/包依赖（图 4-3），兼第 4 章"架构图"
- 新增 **版本管理三件套**：`CHANGELOG.md`、`git tag`、变更单模板
- 新增 **CR-001 数据库脚本分层**：`00-init.sql` 定位为引导脚本，业务表从 `V1__` 起编号
- 新增 `db/README.md`（执行顺序 + 铁律 + 回滚示例）
- 新增 `docs/templates/变更管理与发布检查单.md`（报告 6.5 模板）
- 02 新增 **§11 版本演进与变更管理**（三档变更、8 步升级、联动清单、密钥轮换、冻结规则）
- **P2 规格**：`docs/10-spec.md`（4 表 DDL / 17 个 API + 6 个页面路由 / 统一错误码 / AES-256-GCM / 审计白名单 / R-01…R-34 映射 34 行 / NFR-01 20 会话=5+5+10 并发参数）
- **P2 迁移脚本**：`db/V1__create_core_tables.sql`（users/files/file_permissions/audit_logs，头部含用途/执行命令/回滚 SQL；**已于 11-23 22:58 执行，4 表已建**）
- **P2 评测集**：`docs/20-eval-cases.md`（TC-R01…R34 + TC-S01…S13 = 47 条，手工用例含"输入/查看/判定"）
- **P2 skill 能力包**：`.ai/skills/java-secure-file-system.md`（6 段；6 条安全红线各配"会被拒绝"的代码片段）
- **P2 测试骨架**：`SfsApplication`（≤10 行）+ `src/test/java/com/sfs/acceptance/` 5 类 26 个 @Test；`tools/mvn -q test` 实跑 **26/26 失败、0 error**（接口未实现，符合"先红"）
- **P2 类图对齐**：`docs/uml/03-class.puml` 按 DDL 补 `nonce/sizeBytes/grantedBy/timestamps/actorName/resourceType/sourceIp/userAgent/reasonCode` 等，重渲染 `out/类图.png`
- **P3 骨架**：`/health` → 200 `{"status":"UP"}`；9 个分层空包（config/web/service/mapper/entity/security/crypto/storage/audit）；`application.yml`（8080、`${SPRING_DATASOURCE_*}`、Hikari 20、10 MB 上传上限）、`application-dev.yml`、`logback-spring.xml`（白名单字段 + `logs/app.log` 滚动）
- **P3 错误处理**：`AppErrorController` 替换 whitelabel；`/api/**` 返回 `{"code","message"}`，页面 404/500 无堆栈、无版本号、无路径；安全响应头按 10-spec §6.6 提前落地
- **P3 可执行 jar**：`spring-boot-maven-plugin` 重新打包，`java -jar target/secure-file-system-0.1.0-SNAPSHOT.jar` 可启动（含 `Main-Class`）
- **P3 架构评审**：一句话结论 + 6 个待改点写入 `docs/00-progress.md` §2.1
- **P4-① 认证**：`/api/auth/{csrf,register,login,logout,password,me}`；注册 201 `{id,username,role}`；登录 200 `{username,role}` + 更换 Session id；BCrypt cost 10；5 次失败锁 5 分钟、第 6 次起 429；不存在用户名同节奏计数（LRU 10000/TTL 10 分钟）；退出 204；改密 204 且失效该用户全部会话；未登录 API 401 / 页面 302；最小登录审计（`LOGIN_SUCCESS`/`LOGIN_FAILURE`/`LOGIN_LOCKED`，不记口令）
- **P4-① 测试**：`AuthAcceptanceTest` 6/6 绿；全量 `tools/mvn -q test` = 26 条中 **6 绿 / 20 红 / 0 error**；TC-S11 两类失败（存在/不存在用户名）401 与 429 **逐字节相同**；登录前后 Session id 不同；`/health` 200
- **P4-1-fix 认证竞态与截断**：新增 `security/SessionEpochRegistry`（normalized username → `AtomicLong`，256 条带锁）与 `dto/AuthResult`；登录在查用户前读 epoch，`signIn` 在用户锁内比对，不一致 **401 且不建会话/不写 SecurityContext**；改密在哈希更新后 bump；`register`/`invalidateAll` 同一把用户锁且先失效后移除；登录查库用未截断用户名，`truncate` 只用于 throttle key，>32 字符直接 401（不新增状态码）
- **P4-1-fix 测试**：新增 TC-R06b（旧口令登录不得逃过改密）、TC-R02b（32 字符账号 + 额外字符别名 401）、TC-R02c（register/invalidateAll 并发不残留会话）；3 条先红后绿；全量 **29 = 9 绿 / 20 红 / 0 error**；手工 200 并发旧口令登录 × 同时改密 → 152 个会话全部 401（0 个改密后会话）
- **P4-② 文件**：`POST /api/files`（multipart，201 + `Location`，元信息 6 字段）、`GET /api/files?page=`（每页 20、`created_at DESC, id DESC`、仅本人、`total/totalPages`）、`GET /api/files/{id}`（6 字段）、`GET /api/files/{id}/content`（原始字节 + `Content-Disposition` + `no-store`）、`DELETE /api/files/{id}`（仅所有者 204）；`StorageService` 落盘 `objects/ab/cd/<64hex>`，文件名只作元数据；8 类内容优先识别；10 MB+1 → 413 + §3.2 固定正文（复核修复后），拒绝上传不落盘
- **P4-② 测试**：`FileAcceptanceTest` **6/6 绿**；全量 **29 = 16 绿 / 13 红 / 0 error**（红 = Acl 6 + Audit 4 + Crypto 3）；10 MB 整通过、10 MB+1 → 413 + 固定正文（真实 HTTP）；详情/列表无 storageKey/sha256/nonce/path；`FileMapper.xml` 0 处 `${}`
- **P4-② 构建修复**：`.gitignore` 的 `storage/` 改为 `/storage/`，否则 `src/main/java/com/sfs/storage/` 整个包被忽略（P3 的该包 package-info 实际未入库）
- **P4-② 复核修复（413 正文）**：`spring.servlet.multipart.resolve-lazily: true`；此前真实 Tomcat 的 10 MB+1 由 `DefaultHandlerExceptionResolver` 处理，413 正文为空，`@RestControllerAdvice` 的 413 未执行；惰性解析后 413 返回 §3.2 固定体 `{"code":"PAYLOAD_TOO_LARGE","message":"文件超过 10 MB 限制"}`。MockMvc 的 6/6 不覆盖容器 multipart 上限，证据改为真实 HTTP 18080
- **P4-② 复核审计表**：新增 `docs/reviews/P4-2-审计表.md`（逐项判定 + 真实 HTTP 证据 + B0/A1/非阻断项；AI 建议通过；签字栏待填）
- **P4-③ 访问控制**：`CR-002-未知路径口径`（A1=A：非 API 未知路径已登录 403 / 未登录 302；API 未知路径 404 JSON）；`10-spec` §3.2/附录 D、`20-eval` TC-R11、P3 验收行同步修订
- **P4-③ bootstrap admin**：启动时 `sfs.bootstrap-admin.username/password` 均非空且用户不存在 → 建 `ADMIN/ACTIVE`，BCrypt cost 10；口令只从环境/配置读，0 日志、0 仓库
- **P4-③ R-07**：`SessionAuthManager.requireCurrentUser` 每请求查 `users.status`；禁用后下一请求 401，并 `invalidateAll` 该用户全部会话
- **P4-③ 授权**：`POST /api/files/{id}/permissions`（仅 owner/ADMIN；接收者必须 ACTIVE；禁止转授/自授；`(file_id,grantee_id)` 重复授予 upsert）、`DELETE /api/files/{id}/permissions/{granteeId}`（只置 `revoked_at`）；owner / 有效 VIEW / 有效 DOWNLOAD / ADMIN 边界；列表只含本人 + 有效授权；过期/撤销后下一次访问即 403
- **P4-③ 测试**：`AclAcceptanceTest` **6/6 绿**；新增 `UnknownPathAcceptanceTest` 3/3、`UserStatusAcceptanceTest` 1/1；全量 **33 = 26 绿 / 7 红 / 0 error**（红仅 Audit 4 + Crypto 3）；bootstrap 行实测 `ADMIN/ACTIVE/$2a$10$/60`；撤销/过期后下一次 403；无 DDL、无新依赖、现有测试断言 0 改动
- **P4-③ 修复（所有者接收者）**：`PermissionService.grant` 在“不能授权给自己”之后补“不能授权给文件所有者”（10-spec §3.7.1）；§3.2.1 补对应 400 文案；新增 `AclAcceptanceTest.adminCannotGrantToFileOwner`（ADMIN 授权给文件所有者 → 400 固定正文）。**无 DDL、无新依赖**
- **P4-④ 文件安全（加密与完整性）**：新增 `crypto/MasterKeyProvider`（只读 `SFS_MASTER_KEY`；缺失/空白/非法 Base64/长度≠32 → 启动失败，固定消息不含值）、`crypto/AesGcmObjectCipher`（`AES/GCM/NoPadding`、256 位、12 字节 `SecureRandom` nonce、128 位 tag、AAD=`SFSv1`、落盘 `nonce‖ciphertext‖tag`）、`crypto/EncryptedObject`、`crypto/Sha256`（明文 64 位小写 hex，`MessageDigest.isEqual` 比较）；`StorageService` 写前加密/读后解密；`FileService` 上传算明文 SHA-256、下载先验 nonce + GCM tag + SHA-256 + 长度，失败统一 409 `INTEGRITY_FAILURE`、不返回任何明文文件字节
- **P4-④ 配置/工具**：`application.yml` 增加密钥只读说明与 multipart `file-size-threshold: 10MB`（被接受的 10 MB 内上传不落明文 temp）；`tools/run-dev.ps1` 从进程/用户级环境读 `SFS_MASTER_KEY`，缺失时一条提示并退出；**密钥字面量 0、无 DDL、无新依赖、无新状态码**
- **P4-④ 测试**：`CryptoAcceptanceTest` **4/4 绿**（nonce 唯一、无明文头/标记、篡改失败、下载 SHA 一致）；全量 **34 = 30 绿 / 4 红 / 0 error**（红仅 Audit 4）；真实 HTTP 4145B → 落盘 4173B（+28），hex 无 `%PDF`/marker；篡改 1 字节 409 + 0 明文字节，恢复后 SHA 一致；缺 key 启动 exit 1、固定消息 1 次、无密钥值
- **P4-⑤ 审计日志**：新增 `AuditActions`（14 个 action 原样取自 V1 ENUM、5 个 resource_type、3 个 result、19 个 §5.5 reason，闭合校验，**0 新造**）、`AuditService`（唯一写入/查询入口：宽度截断、CR/LF 去除、`resource_id` 只允许十进制、fail-open）、`AuditLogMapper` + `resources/mapper/AuditLogMapper.xml`（只 SELECT、只 `#{}`、固定 `created_at DESC, id DESC`）、`AuditController`（`GET /api/admin/audit-logs` 规范路径 + 施工卡别名 `GET /api/audit`，仅 ADMIN，默认 20、1–100）；`DbAuditWriter` 改 `REQUIRES_NEW`，使 403/409/413 拒绝在业务事务回滚后仍留痕
- **P4-⑤ 事件接线**：`AuthService` 登出/改密（成功、`BAD_OLD_PASSWORD`、非法新口令）；`FileService` 上传成功 + `BAD_NAME`/`BAD_TYPE`/`OVERSIZE`，下载成功 + 403 `ACCESS_DENIED` + 409 `INTEGRITY_FAILURE`（`TAMPERED`/`DIGEST_MISMATCH`/`OBJECT_MISSING`），删除成功 + `NOT_OWNER`；`PermissionService` 授予/撤销成功 + 拒绝转授 `NOT_OWNER` + `BAD_GRANTEE`；`GlobalExceptionHandler` 容器级 413 写 `FILE_UPLOAD/DENIED/OVERSIZE`；每次管理员查询新增 1 条 `AUDIT_QUERY`
- **P4-⑤ 脱敏与查询**：审计只写 §5.2 九列，`actor_name` ≤32、`user_agent` ≤255、`source_ip` 取 `getRemoteAddr()`；口令/Token/密钥/文件正文/原始文件名在审计、查询响应、应用日志 0 命中；普通用户查审计 403 `拒绝访问` 且无数据，同时写 `ACCESS_DENIED/ROLE_DENIED`；普通用户查询不产生 `AUDIT_QUERY`
- **P4-⑤ 测试**：`AuditAcceptanceTest` **4/4 绿**；全量 **34 = 34 绿 / 0 红 / 0 error（首次全绿）**；真实 HTTP 20 步 → 20 条、5 要素 20/20，新增 27 行 27/27；管理员 4 次查询逐次 `AUDIT_QUERY` delta=1；普通用户查审计 403（含非法参数仍 403）；无 DDL、无新依赖、现有测试断言 0 改动
- **P4-⑥ 管理端账户启停（R-07 收口）**：新增 `PUT /api/admin/users/{id}/status`（同时兼容 10-spec §3.4 的 `PATCH`，同一 handler；仅 ADMIN + CSRF），body `{"status":"ACTIVE"|"DISABLED"}`，成功 200 `{id,username,status}`；`AdminUserService` 负责状态校验、自锁保护（禁用自己、最后一个 ACTIVE ADMIN → 400）与审计；`DISABLED` 立即调用 `ActiveSessionRegistry.invalidateAll(userId)`，目标下一请求即 401、旧会话 `isInvalid()`；启用后重新登录可用
- **P4-⑥ 审计/持久化**：成功写 `USER_STATUS_CHANGE / USER / SUCCESS`，业务规则拒绝写 `USER_STATUS_CHANGE / USER / FAILURE`，非 ADMIN 写 `ACCESS_DENIED / USER / DENIED / ROLE_DENIED`；`UserMapper` + XML 新增 `updateStatus`、`countActiveAdmins`（只 `#{}`）。**无 DDL、无新依赖、无新 ENUM**
- **P4-⑥ 测试**：新增 `AdminUserStatusAcceptanceTest` **3/3 绿**（禁用→旧会话 401/重登 401→审计行→启用可登录；普通用户 403 且目标不变；禁用自己/最后一个 ADMIN 400 且会话保留）；全量 **39/39 绿 / 0 红 / 0 error**；现有测试断言 0 改动
- **P4-⑦ 页面层（Thymeleaf）**：按 `deepseek-frontend-design` skill 先产出 `docs/ui-design.md`（色板/字号/间距/组件规范 + 6 页布局），再新增 `templates/` 6 页（登录/注册/文件/详情/审计/用户）+ `static/css/app.css`（一套 `:root` tokens，无第三方资源）；`PageController` 只做表单绑定与跳转，所有判定仍委托既有 service；表单统一 `th:action`，由 Spring Security 自动注入 `_csrf`；`th:utext` **0 处**
- **P4-⑦ 管理端列表（L7）**：`GET /api/admin/users` 与 `/admin/users` 页面补齐；`AdminUserService.list` 仅返回 `id,username,role,status,createdAt`，无 password_hash / failed_attempts / locked_until；`UserMapper` 只读新增 `findPage/countAll`
- **P4-⑦ 测试/浏览器**：新增 `PageAcceptanceTest` **8/8 绿**，全量 **48/48 绿 / 0 error**；未登录 `/files` 302、普通用户 `/admin/audit` 403、管理员 `/admin/users` 200 含「禁用」、XSS 文件名转义；Edge 158 走完 P8 演示 7 步，Edge/Firefox 160 走完 NFR-04 六条核心流程；Chrome 本机未安装（待补）
- **P4-⑦-fix 上传提示**：`/files` 上传区增加与 R-10 一字不差的文案「支持 PDF / DOCX / TXT / PNG / JPG / JPEG / CSV / ZIP；单文件 ≤ 10 MB」；文件输入增加 `accept=".pdf,.docx,.txt,.png,.jpg,.jpeg,.csv,.zip"`（仅选择器提示，服务端校验一条未少）；`.exe` 被拒后回 `/files` 并显示服务端原文「不支持的文件类型」，列表继续可用
- **P4-⑦-fix 内容协商**：`GlobalExceptionHandler` 对 `Accept` 含 `text/html` 的 API 403/404/409/413 渲染 HTML 错误页，401 → 302 `/login`；`*/*` / `application/json` 继续返回原 JSON（现有断言逐字节不变）。`AppErrorController` 的 HTML 页只显示冻结 `ApiError` 文案 +「返回文件列表」「返回登录」链接，动态值 `HtmlUtils` 转义，无异常文本/路径/堆栈；`JsonAuthenticationEntryPoint` 对 HTML 未登录请求 302
- **P4-⑦-fix 测试**：新增 `UploadHintAndErrorNegotiationAcceptanceTest` **7/7 绿**（文案、`accept`、`.exe` 回显、HTML 403、JSON 403、匿名 302/401、错误页文案/链接）；全量 **56/56 绿 / 0 error**（49 + 7）；真实 HTTP **19 PASS / 0 FAIL / 1 NOTE**；`ContentTypeDetector`/`FileService`/`SecurityConfig` 0 改动；遗留：浏览器 multipart `10 MB+1` 先被 CSRF 过滤器判 403（见审计表 §4.2）
- **P4-cleanup-A 浏览器超限 413（CR-003）**：容器 `max-file-size`/`max-request-size` 由 `10MB/11MB` 调至 `12MB/13MB`，只用于让 `CsrfFilter` 读完 multipart 中的 `_csrf`；业务上限仍是 `10L * 1024 * 1024`。浏览器 `10 MB + 1` 现在返回 **413 HTML**（“文件超过 10 MB 限制”），不再被 CSRF 先手判 403 JSON。`UploadSizeGuardFilter` 在解析前拒绝 **`Content-Length > 12 MB`（= 容器 max-file-size）** 与**无 `Content-Length` 的 chunked multipart**（HTML/JSON，仅已登录，匿名仍走 401/302）；2026-11-27 返工修正原 `>13 MB` 阈值造成的 12–13 MB 死区（12 MB+1 会解析失败并被 CSRF 判 403）。页面级 413 均写 `FILE_UPLOAD / FILE / DENIED / OVERSIZE` 审计
- **P4-cleanup-A 测试**：新增 `UploadSizeGuardAcceptanceTest` **4/4 绿**（浏览器 10 MB+1 → 413 HTML + OVERSIZE 审计；**12,582,913 B 浏览器隐藏域 → 413 HTML + OVERSIZE（F1 回归）**；14 MB → guard 413；API 10 MB+1 → 413 JSON 原样）；全量 **60/60 绿 / 0 error**（56 + 4）；真实容器 HTTP **24 PASS / 0 FAIL**（含 multipart 隐藏域 `_csrf`、chunked 无长度、无 token 仍 403）；`FileService`/`ContentTypeDetector`/`db`/`pom` 0 diff；`AppErrorController` 仅还原 CRLF（ignore-eol diff 为空）
- **P4-cleanup-A 复核后修正**：CR-003 的 L5 与“无 token 仍 403”措辞限定为 ≤12 MB；审计表第 9/14 项同步；`files.html` 注释改 12MB 容器上限说明；12 MB+1 用例去掉 `.with(csrf())`；`check_handoff.py` 卡号正则支持 `P4-cleanup-A`；`00-progress` 状态更新。全量仍 **60/60 绿**，未改产品运行时代码。
- **P4-cleanup-A 复核签字**：用户 2026-11-27 原话“签字 过”授权代录；复核结论 **通过**；审计表 §二 14 项 ✅、§5.1 八条测试点已填、§五已签；复核文档 §10 同步；回执 `target/P4-cleanup-A-复核回执.txt`（gitignored）。签字归属用户，AI 仅按授权代录。
- **P4-cleanup-B 增强测试（test-only）**：新增 `CleanupBTestSupport`、`CleanupBNegotiationAcceptanceTest`（B-01…B-11）、`CleanupCCryptoAcceptanceTest`（C-01…C-05/C-07/C-08）、`CleanupCRealHttpAcceptanceTest`（B-02/B-07/B-11/C-06）；覆盖单源一致性、真实隐藏域表单 10 MB 边界、真实页面 403 HTML 与 API 同句、页面 413 与 OVERSIZE 审计、403/404/409/413 × 3 种 Accept、401/302 矩阵、匿名超限三连、错误页注入无泄漏、409 HTML/JSON 成对、`uploadTooLarge` 413 直测不双写、B-11 阈值变异靶（12,582,913 B）、密文/DB nonce 绑定、三位置篡改、摘要/长度分支、缺对象 500、密钥矩阵 + JUnit 真实进程启动 + 真实 jar 脚本、真实 RANDOM_PORT 10 MB 边界、日志/响应脱敏回归、1000 次 nonce 唯一
- **P4-cleanup-B 复核签字**：用户 2026-11-27 原话“签字 回执”授权代录；复核结论 **通过**；审计表 §七、复核文档 §8 已签；22/22 新增、全量 82/82、`src/main` 0 diff；C-05 进程用例随 `mvn test`、B-07/C-07 验证边界与修复节点写入复核文档 §6.1；回执 `target/P4-cleanup-B-复核回执.txt`（gitignored）。签字归属用户，AI 仅按授权代录。
- **P4-cleanup-B 测试结果（返工后）**：新增 **22/22 绿**；全量 **82/82 绿 / 0 error / 0 skipped**（60 + 22）；`REWORK_ALLOW_TESTS=1` 范围守卫 `SCOPE-GUARD: PASS`（`src/main=0 db=0 pom.xml=0`，仅允许 3 个本卡测试类返工）；新增 111 行 SHA-256 范围基线 `src/test/resources/P4-cleanup-B-scope-baseline.txt`、`tools/check-scope-p4-cleanup-b.sh`、`tools/check-cleanup-b-mutation.sh`、`tools/check-cleanup-b-key-startup.sh`（C-05 真实 jar 启动 5/5 PASS）；审计表 `docs/reviews/P4-cleanup-B-审计表.md`（§四 19 行映射、§五 6 条验证边界：C-05 容器/OS 日志层、B-07 非浏览器 DOM、C-07 非宿主机日志等）

### 变更
- P4-⑥ 新增 `controller/AdminUserController`、`service/AdminUserService`、`dto/UpdateUserStatusRequest`；改 `mapper/UserMapper` + `resources/mapper/UserMapper.xml`（`updateStatus`、`countActiveAdmins`）；新增 `AdminUserStatusAcceptanceTest`。卡面要求 `PUT`，10-spec 既有路径为 `PATCH`，两者映射到同一 handler，**未改 10-spec**
- P4-⑥ 的“最后一个 ADMIN”保护在进程内锁下重读计数（与 P4 其他注册表一致，仅单实例）；禁用成功先落库再失效会话，审计失败不改变业务结果（fail-open）
- P4-⑦ 新增 `controller/PageController`、`resources/templates/**`、`resources/static/css/app.css`、`docs/ui-design.md`；`AdminUserController` 仅新增 `GET /api/admin/users`、`AdminUserService` 仅新增 `list`；只读新增 `UserMapper.findPage/countAll`、`PermissionMapper.findActiveByFile`、`PermissionService.listActive`（复用既有 owner/ADMIN 判定，未改判定语义）；`application.yml` 改 `thymeleaf.check-template-location: true`；新增 `PageAcceptanceTest` 8 条。**无 DDL、无新依赖、无第三方静态资源、无现有测试断言改动**
- P4-⑦ 页面层不改变任何后端判定：登录/注册/上传/删除/授权/撤销/启停/审计查询全部调用既有 service；页面只负责绑定、展示与跳转。`GET /files/{id}` 的 403 由 `FileService` 判定后转成 HTML 错误状态，错误页复用 `AppErrorController`
- P4-⑦-fix 只改展示与响应协商：`templates/files.html`、`static/css/app.css`、`controller/PageController`、`controller/AppErrorController`、`controller/GlobalExceptionHandler`、`security/JsonAuthenticationEntryPoint`，新增 `UploadHintAndErrorNegotiationAcceptanceTest`。`PageController.pageError` 保留 ApiError reason，`AppErrorController` 只接受 `ApiErrors` 白名单内的 reason 并 HTML 转义；容器级 413 在页面通道回 `/files` + 「文件超过 10 MB 限制」。**未改 `ContentTypeDetector`/`FileService`/`SecurityConfig`/`db`/`pom`/10-spec/20-eval/现有断言**
- P4-cleanup-A 按 CR-003 调整上传超限口径：`application.yml` 容器上限 12MB/13MB；新增 `security/UploadSizeGuardFilter`，阈值取容器 `max-file-size`（12 MB），chunked 无长度亦拒绝，`SecurityConfig` 仅加一个 `addFilterBefore(guard, CsrfFilter.class)`；`PageController` 应用层 413 返回 413 HTML、`uploadTooLarge` 补 `OVERSIZE` 审计；`AppErrorController` 仅还原 CRLF。**未改 CSRF 开关/语义、`FileService.MAX_FILE_SIZE`、`ContentTypeDetector`、`db/**`、`pom.xml`、现有测试断言**
- P4-1-fix 只改认证链路：`AuthService`（epoch 读取/不截断查库/改密后 bump）、`SessionAuthManager`（`signIn(AuthResult)` 锁内比对）、`ActiveSessionRegistry`（同锁 register/invalidateAll、先失效后移除）、`AuthController`（仅传参）；新增 `SessionEpochRegistry`、`dto/AuthResult` 与 3 条测试。**无 DDL、无新依赖、无新状态码**，`SecurityConfig` 授权规则未动
- P4-1-fix 的 epoch 为进程内状态，**只保证单实例**；多实例需把代际搬到 `users.auth_version` 列（方案 C，走 CR）
- P4-② 新增 `storage/StorageService`、`storage/SafeFileName`、`storage/ContentTypeDetector`、`entity/FileRecord`、`mapper/FileMapper` + `resources/mapper/FileMapper.xml`、`service/FileService`、`dto/FileMetadata`/`FileDownload`；替换 `FileController` 空列表占位；`GlobalExceptionHandler` 补 413（配合 `resolve-lazily` 才在真实容器路径生效）；`SecurityConfig` 的 `anyRequest().permitAll()` 改 `denyAll()`（§2.2-F 默认拒绝；未知路由 404 口径待 P4-③ 决策）；`application.yml` multipart tmp 指向 `sfs.storage.root`
- P4-② 的 `files.sha256`/`files.nonce` 因 DDL NOT NULL 先写入真实 SHA-256 与随机 12 字节 nonce；**对象仍是明文**，下载不做解密/tag/SHA 校验，P4-④ 改为 `nonce || ciphertext || tag` 并加完整性校验
- P4-② 的对象写入经 `<root>/tmp/` 同盘原子移动；每次写入前重建 `tmp/`，保证测试 `@BeforeEach` 重置存储根后仍可写
- P4-③ 新增 `service/PermissionService`、`service/DeletedFileRegistry`、`service/BootstrapAdminInitializer`、`controller/PermissionController`、`controller/ApiFallbackController`、`entity/FilePermission`、`mapper/PermissionMapper` + `resources/mapper/PermissionMapper.xml`、`dto/GrantPermissionRequest`/`PermissionView`；改 `FileService`（owner/VIEW/DOWNLOAD/ADMIN + 可见性列表 + 墓碑）、`FileMapper` + XML（`EXISTS` 可见性）、`SessionAuthManager`（R-07）、`AuthService`（校验方法改为包内可见）、`application.yml`（bootstrap 两键）。**无 DDL、无新依赖**
- P4-③ 删除文件后写入进程内墓碑，使“所有者访问已删除 id → 404”与“非所有者随机 id → 403”同时成立；未知 `/api/**` 由 `ApiFallbackController` 兜底为统一 404 JSON
- P4-④ 新增 `crypto/MasterKeyProvider`、`crypto/AesGcmObjectCipher`、`crypto/EncryptedObject`、`crypto/Sha256`；改 `StorageService`（写前加密/读后解密）、`FileService`（上传明文摘要 + 下载四重校验）、`dto/ApiException`（`integrityFailure()` 复用 409 `INTEGRITY_FAILURE`）、`application.yml`、`tools/run-dev.ps1`。**无 DDL、无新依赖、无现有测试断言改动**
- P4-④ 的 `files.nonce` 现在与对象头前 12 字节完全一致；`files.sha256` 始终是明文摘要；旧行若仍指向 P4-② 的明文对象，下载会因 GCM/tag 失败返回 409（按卡面不做迁移）
- P4-⑤ 新增 `audit/AuditActions`、`audit/AuditLogEntry`、`service/AuditService`、`controller/AuditController`、`mapper/AuditLogMapper` + `resources/mapper/AuditLogMapper.xml`、`dto/AuditLogView`/`AuditLogPageView`；改 `audit/DbAuditWriter`（`REQUIRES_NEW`）、`service/AuthService`（LOGOUT/PASSWORD_CHANGE，保留两参兼容重载）、`service/FileService`、`service/PermissionService`、`controller/AuthController`、`controller/GlobalExceptionHandler`、`dto/ApiException`（`forbidden()`）。**无 DDL、无新依赖、无新状态码、无现有测试断言改动**
- P4-⑤ 的审计查询 SQL 只有 `SELECT`，`DbAuditWriter` 只有 `INSERT`；全仓无 `UPDATE/DELETE audit_logs`，满足 I-8“审计只追加”
- P4-⑤ 的 `GET /api/audit` 是施工卡点名的附加别名；10-spec §3.4 规范路径仍为 `/api/admin/audit-logs`，两者权限与自审计行为一致
- P4-① 新增 `entity/User`、`mapper/UserMapper` + `resources/mapper/UserMapper.xml`、`service/AuthService`、`controller/AuthController`、`security/`（会话/CSRF 入口/限速/会话注册）、`audit/`（`AuditWriter` + DB 实现）、`dto/`（请求/响应/统一错误）；`ApiErrors` 从 `controller` 迁至 `dto`
- P4-① `SecurityConfig` 由 P3 临时链换成真实链：会话 + CSRF + 401/302 入口 + `Cache-Control: no-store`，保留 P3 安全响应头
- P4-① 数据源 `SPRING_DATASOURCE_URL/USERNAME/PASSWORD` 三项改为**必填无默认**（10-spec §8.2）
- P4-① 临时 `GET /api/files` 返回空分页（仅认证用例第 1 条需要），P4-② 用真实文件服务替换
- `pom.xml` 新增 4 个已批准依赖：`spring-boot-starter-security`、`spring-boot-starter-thymeleaf`（版本交 parent）、`mybatis-spring-boot-starter:3.0.5`（11-24 现查 Maven Central；latest 4.1.0 属 Boot 4 线，3.x 最新即 3.0.5）、`mysql-connector-j`（runtime）；新增 `spring-boot-maven-plugin`
- 排除 `UserDetailsServiceAutoConfiguration`：P3 尚无真实认证实现，避免 Boot 生成默认用户并把口令打印到日志
- P2 阶段的依赖与测试执行配置：仅 web / test / security-test；为适配沙箱无法 fork 子进程，Surefire 采用 `forkCount=0`，测试侧使用 Mockito subclass mock maker（均为构建/测试执行配置，不是业务依赖；`forkCount=0` 在 P7 前迁出）

### 已知限制（P4-①）
- 初始管理员供给（10-spec §8.3）未实现，`adminSession` 相关用例保持红，计划 P4-③ 补
- `LOGIN_DENIED` 不在 10-spec §5.1 action 白名单与 `audit_logs.action` ENUM 中；锁定尝试写 `LOGIN_LOCKED` + `result=DENIED`，不新造枚举
- 测试会向 `users`/`audit_logs` 写入随机用户名与登录事件（本地开发库），未自动清理

### 已知限制（P4-1-fix）
- 代际（epoch）存在 JVM 内存，**单实例假设**；多实例部署时各实例不共享，旧口令会话可能在另一实例逃过改密失效
- 改密“UPDATE 哈希 → bump epoch”之间有微秒级窗口；新口令登录若恰好落入会被 fail-closed 拒 1 次（重试即可）
- epoch 条目只在改密时创建、不淘汰；内存随“改过密的用户数”增长，不随登录尝试增长
- >32 字符登录不查库、不跑 BCrypt、不参与 throttle，恒 401；与真实账号的 429 节奏不同
- 手工并发/截断脚本按卡放在 `target/`（gitignore），不入库；清理 `target/` 后需重新生成

### 已知限制（P4-②）
- **对象仍为明文**；`sha256`/`nonce` 已按 DDL 写入但下载不做 tag/SHA 校验。P4-④ 改为 `nonce(12) || ciphertext || tag(16)` 并加完整性校验
- 列表/详情/下载/删除目前只允许所有者；VIEW/DOWNLOAD 授权、ADMIN 例外与 §3.3 的 403 统一在 P4-③
- 缺失 id 暂统一返回 404（先满足“所有者删除后下载 404”）；P4-③ 需用墓碑/审计判定让“非所有者随机 id”回到 403，并与“存在但无权”响应逐字节一致
- 上传/下载/删除审计事件未写；**已由 P4-⑤ 补齐**
- 上传把 ≤10 MB 明文读入内存（MockMvc 与单文件上限下可接受）；P4-④ 未改流式，改用 multipart `file-size-threshold: 10MB` 避免被接受上传落明文 temp（见 P4-④ 限制）
- MockMvc 的 `FileAcceptanceTest` 不经过容器 multipart 解析，不能验证真实 413 正文；该路径由真实 HTTP 探针覆盖（`target/review-fix-app.log`，gitignore）。P6 的 TC-R09 应保留真实 HTTP/`RANDOM_PORT` 断言

### 已知限制（P4-③）
- “所有者访问自己已删除文件 → 404”用进程内有界 TTL 墓碑（`DeletedFileRegistry`）实现，无 DDL；多实例/重启后降级为 403
- R-07 的每请求状态校验落在 `SessionAuthManager.requireCurrentUser`（所有业务接口），未改 `SecurityConfig`（本卡允许清单不含 `config`）；不经过 controller 的安全链拒绝路径不额外查库
- `PATCH /api/admin/users/{id}/status` 等管理端入口不在本卡；R-07 用测试直接改 `users.status` 验证“禁用后下一请求 401”
- 授权列表 `GET /api/files/{id}/permissions` 未实现（卡面只列 POST/DELETE）；审计事件 `PERMISSION_GRANT`/`PERMISSION_REVOKE`/`ACCESS_DENIED` **已由 P4-⑤ 补齐**
- 重复授予 upsert、ADMIN 可管理、VIEW 不能下载由代码审查 + Acl 用例覆盖；未新增专门用例

### 已知限制（P4-④）
- 上传仍为“先读入内存（≤10 MB）再加密”，未改成流式 `CipherOutputStream`；已把 multipart `file-size-threshold` 设为 10 MB，使被接受的 10 MB 内上传不落明文 temp。超限请求可能被容器临时 spool 后 413
- 下载在内存解密/校验（≤10 MB），符合 10-spec §4.6；不创建明文临时文件
- `INTEGRITY_FAILURE` 审计事件 **已由 P4-⑤ 补齐**（`TAMPERED`/`DIGEST_MISMATCH`/`OBJECT_MISSING`；`NONCE_MISMATCH` 由存储层同一 409 路径覆盖，当前归入 `TAMPERED`）；Audit 4 条已转绿
- “对象缺失 → 500”只有代码审查，没有独立自动化用例；TC-R26 只覆盖篡改
- 测试依赖 `SFS_MASTER_KEY` 环境变量（用户级 `setx`），未在测试资源写密钥字面量；新终端需先注入
- 旧 P4-② 明文对象不做迁移；本机施工时 `storage/` 不存在（0 对象），无需清空。若旧库行仍指向明文对象，下载会 409
- Java `SecretKeySpec` 无法保证内存清零；报告不声称“密钥内存绝对不可提取”

### 已知限制（P4-⑤）
- `USER_STATUS_CHANGE` 仍无调用点：管理端 `PATCH /api/admin/users/{id}/status` 不在 P4-③/P4-⑤ 范围；14 个 action 中 13 个有真实触发，不伪造审计行
- 拒绝审计用 `REQUIRES_NEW` 保证回滚后仍留痕，但在 NFR-01 的 20 并发写路径下可能等待 Hikari 连接（3 s）后 fail-open，丢失该条审计；P5 并发实测时重点观察
- 成功审计行在业务事务提交前（独立事务）落库；若极晚提交失败，可能出现一行 SUCCESS 而接口 500（窗口很窄，P5 可注入验证）
- `GET /api/audit` 别名未写入 10-spec §3.4（仅施工卡点名）；是否长期保留待复核
- `mapper/AuditLogMapper.java` 按 10-spec §8.1 放在 `mapper/`，施工卡“允许改动”只列了对应 XML；未改任何既有 mapper
- 手工探针与审计表证据在 `target/`（gitignore）；`mvn clean` 后需重新生成

### 计划中（P4 起）
- P4 五模块：认证（已完成）→ 文件（已签字）→ 权限（已签字）→ 加密（已签字）→ 审计（施工完成，待复核）

---

## [0.1.0] - 2026-11-23

首个开发基线。只有工程骨架与文档，尚无业务代码。

### 新增
- **工程骨架**：`pom.xml`（Spring Boot 3.5.16，Java 21），Maven 目录结构
- **数据库脚本**：`db/00-init.sql`（建库 `secure_file_db` + 账号 `sfs_app`，随机口令；**不含业务表**，业务表见 `db/V1__create_core_tables.sql`，P2 产出）
- **工程内工具链**：`.tools/jdk-21`（Temurin 21.0.13.1 LTS）、`.tools/apache-maven-3.9.16`，
  由 `tools/install-tools.ps1` 安装；`tools/mvn`、`tools/mvn.cmd` 固定 `JAVA_HOME` 与本地仓库 `.m2repo/`
- **UML 设计图（5 张）**：`docs/uml/`
  - 用例图（图 2-1）、部署图（图 4-1）、类图（图 4-2）
  - 登录认证时序图（图 7-1）、下载与越权校验时序图（图 7-2）
  - 渲染引擎 `tools/plantuml.jar`，使用内置 `jdot` 布局，无需安装 Graphviz
- **需求文档**：`docs/00-intent.md`（意图、需求表、可验收标准）
- **流程文档**：`docs/00-kickoff.md`、`docs/00-progress.md`、`docs/30-ai-log.md`
- **报告规划**：`01-报告大纲.md`、`02-整体工作流程.md`、`03-开发环境列表.md`
- **变更管理模板**：`docs/templates/变更管理与发布检查单.md`

### 变更
- 工具链方案由"安装到系统"改为"装在工程内 `.tools/`"，不修改系统环境变量

### 修复
- PlantUML 在 JDK 21+ 导出 PNG 报 `IllegalAccessError`：改用 `--add-exports` 参数
- PlantUML 找不到 Graphviz：改用 `!pragma graphviz_dot jdot`（内置 Java 版布局引擎）

### 已知限制
- 系统 `JAVA_HOME` 为空，需通过 `tools/mvn` 调用，直接敲 `mvn` 会用到系统 JDK 24
- MySQL96 服务为手动启动类型，重启电脑后需 `Start-Service MySQL96`
- 业务表尚未创建（`V1__` 在 P3/P4 落地）

---

## 版本号对照

| 版本 | 阶段 | 里程碑 |
|---|---|---|
| 0.1.0 | P0–P1 + 设计图 | 骨架、需求、UML 就位 |
| 0.2.0 | P2–P3 | 规格、评测集、可启动骨架 |
| 0.3.0 | P4 | 五模块主体完成 |
| 0.9.0 | P5–P6 | 渗透验证、度量完成（候选发布；P6 于 2026-11-28 签字，D-01 闭环） |
| 1.0.0-rc | P7 | 文档与打包：综合报告、README、可运行 zip（**无 PPT**，用户 2026-11-28 决定） |
| 1.0.0 | P8 | 最终提交/答辩（按复核与答辩反馈收口） |
