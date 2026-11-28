# 总进度台账

> **用途**：跨会话的唯一进度源。每个子会话开工先读这份；收工必须回来改这份。
> **原则**：聊天记录不算证据，只有写进文件或 commit 的才算。
> **维护**：总进度会话（本对话）负责汇总与发卡；每个子会话交回「交接块」（格式见 [00-kickoff.md](00-kickoff.md)）。
> **配套**：[02-整体工作流程.md](../02-整体工作流程.md)（做什么）｜[00-kickoff.md](00-kickoff.md)（每个会话怎么开）

---

## 0. 当前状态

| 项 | 值 |
|---|---|
| 当前阶段 | **P6 度量与达成分析**（P5 已签；D-01 并入 P6-0 首小时，不单开三轮） |
| 当前步骤 | P6 卡已发（§4.6）：P6-0 修 D-01 → 度量表 → 8.5 回填；**C5 已由中台关闭** |
| 状态 | 全量 **89/89 绿 / 0 error / 0 skipped**（基线 82 + 新增 7）；13 条 S 全有 evidence；NFR-01 2965 请求 **0 失败 / 0 5xx**；NFR-02 p95：列表 6.2 ms、登录 146 ms、10 MB 下载 220 ms；C-fix 5/5 + 正常启动结构日志；C-1 不回归；缺陷 **D-01** 已登记（认证审计非 fail-open）；复核 22 项全 ✅（C1–C3 补正后）、8 条证据复现；签字 2026-11-28（授权代录），回执 `docs/reviews/P5-复核回执.md` |
| 阻塞 | 无（D-01 = P6-0；P5 未改业务代码） |
| 今日目标 | ✅ P5 签字；✅ 中台独立复跑 89/0/0/0；✅ C5 关闭；⏳ 开 P6（首小时 P6-0 修 D-01 → 90 绿）；**共享库已清空，P6 会话需先 bootstrap ADMIN** |

---

## 1. 阶段进度

状态取值：`未开始` / `进行中` / `待验收` / `已完成` / `打回`

| 阶段 | 子会话标题 | 状态 | 产出物 | 验收标准 |
|---|---|---|---|---|
| P0 环境准备 | `P0 环境准备` | 已完成（总会话复核 ✅） | `.tools/` 工具链；`pom.xml`、`.gitignore`、`db/00-init.sql`；`sfs_app` 可连库；首次提交 `fb71844` | 4/4：`mvn -v` 正常；`mvn -q -DskipTests package` BUILD SUCCESS；`mysql -u sfs_app ... select 1` 返回 1；`git status` 干净 |
| P1 意图与需求 | `P1 意图与需求` | 已完成（总会话复核 ✅，修正 3 处） | `docs/00-intent.md`：意图（G1–G3）、34 条功能需求 R-01…R-34、8 条 NFR、威胁 S-01…S-13、追溯矩阵（34+13 行）；复核补 §7.5「404/403 口径」 | 34/34 需求有量化验收标准 + 验证方法；S-01…S-10 与 02 P5 同序；禁用词 0 命中 |
| P2 规格与评测集 | `P2 规格与评测集` | **已完成（总会话复核 ✅）** | `docs/10-spec.md`（4 表 DDL / 接口表 / AES-GCM / 审计脱敏 / R-01…R-34 附录 / NFR-01 并发参数）；`db/V1__create_core_tables.sql`；`docs/20-eval-cases.md`（47 条）；`.ai/skills/java-secure-file-system.md`（6 段 6 红线）；测试骨架 5 类 26 @Test（全红）；`docs/uml/03-class.puml` 已按 DDL 对齐 | 规格可让未参与者照做；`tools/mvn -q test` 编译成功、测试实跑、**26/26 失败**（不是编译错）；10-spec 附录 34 行、20-eval 47 条、skill 6 段/6 红线、数字与 intent 一致、`db/V1__` 与 DDL 逐字段一致、密钥字面量 0。复核：实跑 26/26 红 0 error；DDL 4 表 identical；TC 34+13；skill 6 段 6 红线 |
| P2.5 UML 设计图 | （无子会话，用户补做） | 已完成 | 6 张：用例 / 部署 / 类 / 包(架构) / 登录时序 / 下载时序，`docs/uml/` + `out/*.png` | 6 张渲染通过、中文无乱码、与 R 表一致 |
| P3 骨架与架构评审 | `P3 骨架` | **已完成（总会话复核 ✅）** | 可启动工程（`target/secure-file-system-0.1.0-SNAPSHOT.jar`，Main-Class 已设）；9 个分层包（config/web/service/mapper/entity/security/crypto/storage/audit）；`application.yml`/`application-dev.yml`/`logback-spring.xml`；`/health`、统一错误页/JSON、P3 临时 SecurityConfig；架构评审（§2.1）；复核后 `web/` 拆为 `controller/`+`dto/` | 8080 `/health` → 200 `{"status":"UP"}`；`-DskipTests package` BUILD SUCCESS 且 jar 含 Main-Class；`test` 26/26 红、0 error；`/no-such-page` 已登录 403 / 未登录 302（CR-002 修订，原记 404）正文无堆栈；mybatis 单版本无冲突；密钥/口令字面量 0 |
| P4-① 用户与认证 | `P4-1 认证` | **已完成（签字 ✅ 2026-11-25，授权代录）** | `AuthController`/`AuthService`/`UserMapper`+XML/`User`；BCrypt cost 10；`SecurityConfig` 真实会话+CSRF 链；`LoginThrottle`（LRU 10000/TTL 10min）；登录 `changeSessionId()`；改密失效全部会话；`AuditWriter`+`DbAuditWriter`（仅登录事件）；`ApiAuthenticationFilter`（未登录 API 401 / 页面 302）；数据源三项必填 | 认证 6/6 绿；全量 26 = 6 绿 / 20 红 / **0 error**；TC-S11 两类失败 401 与 429 逐字节相同；登录前后 Session id 变化；`/health` 200；口令/密钥字面量 0。**认证判定见 `docs/reviews/P4-1-认证审计表.md`** |
| P4-①-fix 竞态与截断修复 | `P4-1-fix` | **已完成（复核签字 ✅ 2026-11-25）** | 新增 `security/SessionEpochRegistry`、`dto/AuthResult`；改 `AuthService`（先读 epoch、查库不截断、改密后 bump）、`SessionAuthManager`（锁内比对 epoch，失败 401）、`ActiveSessionRegistry`（register/invalidateAll 同锁，先失效后移除）、`AuthController`（仅传参）；新增 3 条测试：TC-R06b/R02b/R02c；审计表 `docs/reviews/P4-1-fix-审计表.md` | 29 条 = **9 绿 / 20 红 / 0 error**（原 26 条结果不变）；3 条新测试先红后绿；手工 200 次旧口令并发登录 → 改密后 152 个会话全部 401（`max_start=0.130s`，0 个改密后会话）；33 字符别名 401、32 字符本人 200；无 DDL / 新依赖 / 新状态码 |
| P4-② 文件管理 | `P4-2 文件` | **已完成（复核签字 ✅ 2026-11-25）** | 新增 `storage/StorageService`（`objects/ab/cd/<64hex>`、根内路径断言、tmp 原子移动）、`SafeFileName`、`ContentTypeDetector`（8 类魔数/内容）；`entity/FileRecord`、`mapper/FileMapper`+XML（`#{}` 绑定）、`service/FileService`、`dto/FileMetadata`/`FileDownload`；替换 `FileController` 空列表占位；`GlobalExceptionHandler` 补 413；`SecurityConfig` 改默认拒绝；修正 `.gitignore` 的 `storage/` 误伤 `com/sfs/storage`；复核修复：`application.yml` 加 `spring.servlet.multipart.resolve-lazily: true`（真实 413 正文） | **FileAcceptanceTest 6/6 绿**；全量 **29 = 16 绿 / 13 红 / 0 error**；10 MB 整通过、10 MB+1 → 413 + §3.2 固定正文（真实 HTTP 18080；MockMvc 仅覆盖服务层）；被拒上传 `objects/` 不变；详情仅 6 字段（无 storageKey/sha256/nonce/path）。**卡面 26 条/12 绿/14 红是 P4-1-fix 前的旧计数**：实际多出 3 条 P4-1-fix 测试，且 `CryptoAcceptanceTest.downloadMatchesUploadedSha256` 因 P4-② 下载字节而自然转绿；14 红口径 → 13 红 |
| P4-③ 访问控制 | `P4-3 权限` | **已完成（签字 ✅ 2026-11-25，授权代录）** | `CR-002`（未知路径 403/302 + API 404）；`BootstrapAdminInitializer`（两键非空且用户不存在 → ADMIN/ACTIVE、BCrypt 10、不写日志/仓库）；`SessionAuthManager.requireCurrentUser` 每请求查 `users.status`，禁用即 401 + 失效该用户全部会话；`PermissionService`/`PermissionController`/`PermissionMapper`+XML/`FilePermission`/`GrantPermissionRequest`/`PermissionView`（授予/撤销/过期/重复授予 upsert）；`FileService` 的 owner/VIEW/DOWNLOAD/ADMIN 判定、列表 `EXISTS` 可见性、删除墓碑；未知 API 兜底 `ApiFallbackController`；新增 `UnknownPathAcceptanceTest`（3）与 `UserStatusAcceptanceTest`（1） | **AclAcceptanceTest 7/7 绿**（原 6/6 + 1 回归）；新增 A1 3/3、R-07 1/1 绿；全量 **34 = 27 绿 / 7 红 / 0 error**（红仅 Audit 4 + Crypto 3，P4-④/⑤ 未实现）；未知路径已登录 403 / 未登录 302 / API 404 JSON，正文无对象字节；禁用后下一请求 401 且 Session 已失效；撤销/过期后下一次访问 403；bootstrap admin 实测 `ADMIN/ACTIVE/$2a$10$/60`；修复 `06d140e`（owner 接收者 400）；复核签字 2026-11-25（授权代录）；回执 `target/P4-3-复核回执.txt` |
| P4-④ 文件安全 | `P4-4 加密` | **已完成（签字 ✅ 2026-11-25，授权代录）** | AES-256-GCM 落盘（`nonce(12)‖ciphertext‖tag(16)`，AAD=`SFSv1`）、SHA-256 明文摘要、`MasterKeyProvider`（只读 `SFS_MASTER_KEY`，缺失/非法即启动失败）；`StorageService` 写前加密/读后解密；`FileService` 下载前 nonce+GCM+SHA+长度四重校验，失败 409 `INTEGRITY_FAILURE`、0 字节文件内容；`application.yml` multipart 10 MB 内存阈值；`tools/run-dev.ps1` 读用户级密钥 | Crypto 4/4 绿（nonce 唯一、无明文头、篡改失败、SHA 一致）；全量 **34 = 30 绿 / 4 红 / 0 error**（红仅 Audit 4）；缺 key 启动 exit 1 且固定消息仅 1 次、无密钥值；手工 hex 无 `%PDF`/marker；篡改 1 字节 409 + 0 明文字节、恢复后 SHA 一致；仓库/配置密钥字面量 0；无 DDL/新依赖；复核签字 2026-11-25（授权代录）；回执 `target/P4-4-复核回执.txt` |
| P4-⑤ 审计日志 | `P4-5 审计` | **已完成（签字 ✅ 2026-11-25，授权代录）** | `audit/AuditActions`（14 action / 5 resource_type / 3 result / 19 reason 常量 + 闭合校验）、`service/AuditService`（唯一写入/查询入口、截断、fail-open）、`mapper/AuditLogMapper`+XML（只 SELECT）、`controller/AuditController`（`/api/admin/audit-logs` + 卡片别名 `/api/audit`，仅 ADMIN，默认 20、1–100、时间倒序）；`DbAuditWriter` 改 `REQUIRES_NEW`（拒绝回滚也留痕）；`AuthService` 登出/改密（成功/失败）、`FileService` 上传/下载/删除 + 403/404/409/413/缺对象、`PermissionService` 授予/撤销/拒绝转授、`GlobalExceptionHandler` 容器级 413 全部写审计 | **Audit 6/6、全量 36/36 绿**；手工 20 步→20 条，5 要素 20/20；F-1 CSRF 403 留痕（行 3273/3274）与 F-2 `NONCE_MISMATCH`（行 3278）已修复复验；普通用户 `/api/audit` 403 且 0 数据，管理员每次查询 +1；脱敏 0 命中；无 DDL、无新依赖；回执 `target/P4-5-复核回执.txt` |
| P4-⑥ 管理端账户启停 | `P4-6 管理端` | **已完成（签字 ✅ 2026-11-26，授权代录）** | 新增 `AdminUserController`（`PUT`/`PATCH /api/admin/users/{id}/status`，仅 ADMIN）、`AdminUserService`（状态校验、自锁保护、`USER_STATUS_CHANGE` 审计、禁用即 `invalidateAll`）、`dto/UpdateUserStatusRequest`；`UserMapper`+XML 新增 `updateStatus`/`countActiveAdmins`；新增 `AdminUserStatusAcceptanceTest` 3 条；建 `docs/reviews/P4-6-审计表.md`（签字栏留空） | **3/3 绿；全量 39/0/0**；禁用后旧会话立即 401、重登 401；启用后可正常登录；审计行含 actor/资源/结果；普通用户 403；禁用自己/最后一个 ADMIN 400；无 DDL、无新依赖 |
| P4-⑦ 页面层 | `P4-7 页面` | **已完成（签字 ✅ 2026-11-26，授权代录）** | `templates/` 6 页 + `static/css/app.css`（tokens）+ `PageController`（页面表单/详情/审计/用户/退出）；`AdminUserController` 新增 `GET /api/admin/users`、`AdminUserService.list`；`UserMapper`/`PermissionMapper` 只读分页/授权列表；`docs/ui-design.md`；`PageAcceptanceTest` 9 条（含 F-1 回归）；F-1 整改 `de94adb` | 全量 **49/49**；XSS 文件名转义、CSRF 隐藏域、未登录 302、普通用户 403（含 `?page=abc`）全绿；Edge 158 独立 64/64，P8 7 步 + NFR-04 六流程；Firefox 施工侧 40/40；Chrome 按用户 2026-11-26 决定暂缓；F-5/F-6 定时 |
| P4-⑦-fix 上传提示与错误页 | `P4-7-fix 上传提示` | **已完成（2026-11-26 签字，授权代录）** | `templates/files.html`（R-10 原文提示 + 8 类 `accept`）、`static/css/app.css`（`.upload-hint`/`.error-page`）、`PageController`（`pageError` 保留 reason；容器 413 回 `/files` + 固定文案）、`AppErrorController`（HTML 错误页：冻结文案 + `/files`、`/login` 链接）、`GlobalExceptionHandler`（403/404/409/413 按 `Accept` 协商；401 HTML→302）、`JsonAuthenticationEntryPoint`（HTML 未登录→302）；新增 `UploadHintAndErrorNegotiationAcceptanceTest` 7 条；审计表 `docs/reviews/P4-7-fix-审计表.md`；复核文档 `docs/reviews/P4-7-fix-复核.md`；回执 `target/P4-7-fix-复核回执.txt` | 新增 **7/7 绿**；全量 **56 = 49 + 7 绿 / 0 error**；独立 HTTP **34 PASS / 0 FAIL / 1 NOTE**；`ContentTypeDetector`/`FileService`/`SecurityConfig` 0 diff；现有 49 条断言 0 改动。遗留 L1–L6 已全部入回执：L1 浏览器 `10 MB+1` 的 CSRF 先手需 CR，L2 页面 413 审计，L3 真实浏览器 UI，L4 409 HTML，L5 EOL 噪声，L6 Chrome 暂缓 |
| P4-cleanup-A 超限 413 | `P4-cleanup-A` | **已完成（签字 ✅ 2026-11-27，授权代录）** | 上一轮复核 12✅/1❌/1⚠️（`docs/reviews/P4-cleanup-A-复核.md`）；本轮复核 **14✅/0❌/0⚠️**（`docs/reviews/P4-cleanup-A-复核-返工.md`）；F1 返工：guard 阈值由 >13 MB 改为 **>12 MB（= 容器 max-file-size）**，chunked 无长度直接 413 + OVERSIZE；`application.yml` 容器 12MB/13MB（业务仍 10 MB）；`UploadSizeGuardFilter`（CL>12 MB 或 chunked 早拒绝、HTML/JSON、OVERSIZE 审计）；`SecurityConfig` 仅 `addFilterBefore(guard, CsrfFilter.class)`；`PageController` 应用层 413 → 413 HTML、`uploadTooLarge` 审计（本次仅注释）；`AppErrorController` 仅 CRLF；新增 `UploadSizeGuardAcceptanceTest` **4 条**（含 12,582,913 B F1 回归）；CR-003 已补 2026-11-27 更正；审计表已签（§二 14✅、§5.1 8 条测试点、§五授权代录） | 新增 **4/4 绿**；全量 **60/60 绿 / 0 error**（56 + 4）；真实 HTTP **24 PASS / 0 FAIL**：浏览器 10 MB+1 → 413 HTML 无 CSRF JSON、**12,582,913 B → 413 HTML 无 CSRF JSON**、14 MB → guard 413、chunked → 413、API → 413 JSON、已登录无 `_csrf` 的 10 MB+1 → 403；审计 6 条 OVERSIZE + 1 条 CSRF；`FileService`/`ContentTypeDetector`/`db`/`pom` 0 diff；`AppErrorController` ignore-eol diff 为空 |
| P4-cleanup-B 测试补强 | `P4-cleanup-B` | **已完成（签字 ✅ 2026-11-27，授权代录）** | **19 条编号 / 20 个方法**增强测试（B-01…B-11、C-01…C-08；含 P4-cleanup-A 回执 L2 的 `uploadTooLarge` 直测、L8 匿名矩阵）；新增 `CleanupBTestSupport`/`CleanupBNegotiationAcceptanceTest`（10）/`CleanupCCryptoAcceptanceTest`（7）/`CleanupCRealHttpAcceptanceTest`（3）、111 行哈希基线、`tools/check-scope-p4-cleanup-b.sh`、`tools/check-cleanup-b-mutation.sh`；审计表 `docs/reviews/P4-cleanup-B-审计表.md`；产品代码 0 改动 | 新增 **22/22 绿**；全量 **82/82 绿 / 0 error / 0 skipped**（基线 60）；`src/main`、`db`、`pom.xml`、10-spec、20-eval、intent、uml 0 diff；现有测试断言 0 改动；`REWORK_ALLOW_TESTS=1` 范围守卫 `SCOPE-GUARD: PASS`；B-11 变异 13 MB 必须红 |
| P4-cleanup-C 部署态验证 | `P4-cleanup-C` | **已完成（签字 ✅ 2026-11-27，授权代录；中台复跑 C-1 PASS）** | 新增 `tools/verify-cleanup-c.sh`、`tools/deploy-c1.sh`、`tools/logback-c1.xml`、`tools/logback-c3.xml`、`tools/c2-browser.js`；审计表 `docs/reviews/P4-cleanup-C-审计表.md`；证据 `docs/reviews/evidence/P4-cleanup-C/**`；3 门：C-1 部署脚本+非法 key 日志、C-2 Edge 浏览器 DOM、C-3 宿主机轮转日志；产品代码 0 改动；截止 **2026-12-04 18:00** | 三关实测：C-1 5/5（exit 1、冻结 1 次、0 栈帧/路径/key）、C-2 Edge 158 → 403 冻结 DOM（无 JSON/storageKey/路径，附截图/源码/access log）、C-3 1MB×3 轮转 4 文件 19910 行 0 命中；全量 **82/82**；三份证据入审计表、可复现命令、无伪称（无 Docker/Chrome）；C 未签不得进 P5 |
| P5 安全渗透 | `P5 渗透` | **已完成（签字 ✅ 2026-11-28，授权代录）** | `docs/evidence/S-01.md`…`S-13.md`（13 条）+ `raw/` 原始输出；`P5-nfr01-summary.md`/`P5-nfr02-summary.md`/`P5-nfr01-requests.csv`（2965 行）；`F-6-crypto-matrix.md`（8/8）；`F-5-cleanup.md`；`P5-audit-fault-injection.md`；`defects.md`（D-01 + 3 观察）；`tools/p5-lab.sh`、`tools/bench/loadgen.py`、`tools/verify-cleanup-c-fix.sh`；新增测试 7 条；`src/main/resources/logback-spring.xml`（仅 P5-0 C-fix）；`docs/reviews/P5-审计表.md` | 13/13 有“做法+结果+证据”；NFR-01 5xx=0、失败率 0%；NFR-02 三项达标；全量 89/89；缺陷登记（D-01）；C-fix 5/5；F-5 归零；范围 diff 仅 logback + 测试基线哈希；复核 22 项全 ✅、8 条证据复现、NFR-01 4.95 req/s 量级一致；D-01 转 C4 |
| P6 度量与分析 | `P6 度量` | 未开始 | 覆盖率、通过率、返工数、达成度表 | 2.5 节每一行都有结论 |
| P7 文档与打包 | `P7 文档打包` | 未开始 | 报告、PPT、README、`学号_姓名.zip` | 新机照 README 1 小时内能跑起来 |
| P8 提交与答辩 | `P8 提交` | 未开始 | 打印版、电子版、演示脚本 | 断网可演示 |

---

## 2. 会话索引（每开一个子会话，加一行）

| # | 会话标题 | 日期 | 范围（改了哪些文件） | 结论 | 证据 |
|---|---|---|---|---|---|
| 1 | `P0 环境准备` | 11-23 | 新增 `pom.xml`、`.gitignore`、`db/00-init.sql`；更新 `docs/00-progress.md`、`docs/30-ai-log.md`（未改 `.tools/` 与 01/02/03） | **4/4 全绿**：工程可构建，git 就绪，`sfs_app` 连接成功 | `mvn -v`；`mvn -q -DskipTests package` BUILD SUCCESS；`select 1` 返回 1（用户终端）；首次提交 `fb71844`；总会话复核：build 实跑通过、`git log` 2 条、MySQL96 RUNNING |
| 2 | `P1 意图与需求` | 11-23 | 新增 `docs/00-intent.md`（221 行）；更新 `docs/00-progress.md`、`docs/30-ai-log.md`（未改 src/pom/db/.tools 与 01/02/03） | R-01…R-34（P0 30 / P1 4）、NFR-01…08、S-01…S-13；追溯矩阵 34+13 行；禁用词 0 命中。总会话复核：计数属实，修正 3 处（MySQL 版本、NFR-06 措辞、新增 403/404 口径） | 校验脚本：R 表 34=34 且顺序一致、S 表 13=13、8 张表无裂行、验收标准 34/34 含数字、验证方法 34/34 合法；提交 `780d7f0` |
| 3 | （无子会话）UML 补充 + 三文档复核 | 11-23 | 新增 `docs/uml/`（5 张 puml + PNG + README）、`tools/plantuml.jar`；修订 `01/02/03` 与 `docs/00-intent.md` | 5 张图重渲染通过；三文档复核修正 6 处（MySQL 状态、.m2→.m2repo、角色数、架构图缺口、P2.5 待办、锁定枚举漏洞） | 见 `git log` 与本次提交 |
| 4 | （无子会话）版本管理 + 第 6 张图 | 11-23 | 新增 `CHANGELOG.md`、`docs/changes/CR-001`、`docs/templates/`、`db/README.md`、`06-package.puml`；`.gitignore` 排除 `plantuml.jar` 并重写历史瘦身 | 建立 v0.1.0 基线 | `git tag v0.1.0`；`.git` 6.1 MB → 1.3 MB |
| 5 | `P2 规格与评测集` | 11-23 | 新增 `docs/10-spec.md`、`db/V1__create_core_tables.sql`、`docs/20-eval-cases.md`、`.ai/skills/java-secure-file-system.md`、`src/main/java/com/sfs/SfsApplication.java`、`src/test/**`（5 类 + 支撑类）；更新 `docs/uml/03-class.puml`/`out/类图.png`、`pom.xml`（仅 3 个批准依赖 + 沙箱构建参数 `forkCount=0`）、`docs/00-progress.md`、`docs/30-ai-log.md`、`CHANGELOG.md` | **26/26 红**（断言失败，0 error）；自检 59 项 0 错；4 表 DDL 逐字段一致；类图已对齐 | 提交 `docs: P2 规格、评测集与测试骨架`；见 `git log --oneline -1`；自检脚本输出 59 OK / 0 ERR |
| 6 | `P3 骨架` | 11-24 | 更新 `pom.xml`（+security/thymeleaf/mybatis-spring-boot-starter 3.0.5/mysql-connector-j runtime + `spring-boot-maven-plugin`）；新增 `src/main/java/com/sfs/{config,web,service,mapper,entity,security,crypto,storage,audit}`（`HealthController`、`GlobalExceptionHandler`、`AppErrorController`、`SecurityConfig`、9 个 package-info）；新增 `application.yml`/`application-dev.yml`/`logback-spring.xml`；更新 `docs/00-progress.md`、`docs/30-ai-log.md`、`CHANGELOG.md`（未改 10-spec/01/02/03/uml/db/tools） | **验收 6/6 全绿**：8080 `/health` 200；jar Main-Class 已设；26 红 0 error；404 无堆栈；mybatis 单版本；密钥 0。评审结论与 6 个待改点见 §2.1 | 提交 `feat: P3 可启动骨架与 /health`；证据：`target/p3-test-final.log`、`target/deptree.txt`、`logs/app.log`（均 gitignore） |
| 7 | `P4-1 认证` | 11-24 | 新增 `entity/User.java`、`mapper/UserMapper.java`、`resources/mapper/UserMapper.xml`、`service/AuthService.java`、`controller/AuthController.java`、`controller/FileController.java`（P4-① 仅空列表占位）、`security/` 7 类、`audit/` 3 类、`dto/` 9 类；修改 `config/SecurityConfig.java`、`controller/GlobalExceptionHandler.java`、`controller/AppErrorController.java`、`resources/application.yml`；删除 `controller/ApiErrors.java`（迁入 `dto/`）；更新台账/ai-log/CHANGELOG（**未改 `src/test/**`、10-spec、20-eval、intent、uml、db、01/02/03**） | **AI 预审通过，待人工签字**：认证 6/6 绿；全量 26 = 6 绿 / 20 红 / 0 error；TC-S11 401/429 逐字节相同；Session id 前后不同；`/health` 200；审计登录事件 action/result/reason 合规、BCrypt 全为 `$2a$10$` 60 字符；口令/密钥字面量 0 | 提交 `feat: P4-1 认证（注册/登录/锁定/会话）`；证据：`target/p4-1-test-final.log`、`target/manual-auth-check.sh`、`target/manual-tmp/`、`logs/app.log`（均 gitignore）；待总会话复核 §2.1 与认证 Diff |
| 8 | `P4-1-fix 竞态与截断` | 11-24 | 新增 `security/SessionEpochRegistry.java`、`dto/AuthResult.java`、`src/test/java/com/sfs/unit/`（2 类）、`acceptance/AuthEpochAcceptanceTest.java`；修改 `AuthService`/`SessionAuthManager`/`ActiveSessionRegistry`/`AuthController`；新建 `docs/reviews/P4-1-fix-审计表.md`；更新台账/ai-log/CHANGELOG（**未改 10-spec、20-eval、intent、db、uml、pom、现有测试断言**） | **施工完成，待复核签字**：3 条新测试先红后绿；全量 29 = **9 绿 / 20 红 / 0 error**（原 26 条不变）；手工 200 并发旧口令登录 → 152 会话全部 401（`max_start=0.130s`，0 个改密后会话）；33 字符别名 401；无 DDL / 新依赖 / 新状态码 | 提交 `fix: P4-1 认证竞态与用户名截断`；证据：`target/p4-1-fix-red-unit.log`、`target/p4-1-fix-red-r06b.log`、`target/p4-1-fix-test-final.log`、`target/p4-1-fix-race-result.txt`、`target/p4-1-fix-username-result.txt`、`target/manual-race-check.py`、`target/manual-username-check.py`（均 gitignore） |
| 9 | `P4-2 文件` | 11-25 | 新增 `storage/StorageService`、`storage/SafeFileName`、`storage/ContentTypeDetector`、`entity/FileRecord`、`mapper/FileMapper` + `resources/mapper/FileMapper.xml`、`service/FileService`、`dto/FileMetadata`、`dto/FileDownload`；改 `controller/FileController`、`controller/GlobalExceptionHandler`（413）、`dto/ApiErrors`/`ApiException`、`dto/FilePageView`、`config/SecurityConfig`（默认拒绝）、`application.yml`（multipart tmp + `resolve-lazily`）、`.gitignore`（`storage/` → `/storage/`，否则 `com/sfs/storage` 被忽略）；更新台账/ai-log/CHANGELOG（**未改 `src/test/**`、10-spec、20-eval、intent、uml、db、01/02/03**） | **复核发现真实 413 正文为空，已修；待签字**：`FileAcceptanceTest` 6/6 绿；全量 **29 = 16 绿 / 13 红 / 0 error**；10 MB 整通过、10 MB+1 → 413 + §3.2 固定正文（真实 HTTP 18080）；被拒上传 `objects/` 文件数不变；详情/列表响应无 storageKey/sha256/nonce/path；`FileMapper.xml` 0 处 `${}` | 提交 `feat: P4-2 文件（上传/列表/下载/删除）`；复核修复提交 `fix: P4-2 413 正文（multipart 惰性解析）`；证据：`target/p4-2-file.log`、`target/p4-2-test-final.log`、`target/p4-2-tenmb.log`、`target/p4-2-mismatch.log`、`target/review-fix-app.log`、`target/review-fix-file-test.log`、`target/review-fix-full-test.log`（均 gitignore） |
| 10 | `P4-3 权限` | 11-25 | 新增 `docs/changes/CR-002-未知路径口径.md`、`docs/reviews/P4-3-审计表.md`（空表）、`BootstrapAdminInitializer`、`PermissionService`/`PermissionController`/`PermissionMapper`+XML、`FilePermission`/`GrantPermissionRequest`/`PermissionView`、`DeletedFileRegistry`、`ApiFallbackController`、`UnknownPathAcceptanceTest`、`UserStatusAcceptanceTest`；改 `SessionAuthManager`（R-07 每请求状态 + 会话清理）、`FileService`/`FileMapper`+XML（授权可见性/墓碑/ADMIN 边界）、`AuthService`（校验方法可见性）、`application.yml`（bootstrap 两键）、`10-spec` §3.2/附录 D、`20-eval` TC-R11、`00-progress` P3 行（**未改现有测试断言、`db/**`、`pom.xml`、01/02/03、intent、uml**） | **施工完成，待复核**：Acl 6/6、A1 3/3、R-07 1/1 绿；全量 33 = 26 绿 / 7 红 / 0 error（红仅 Audit 4 + Crypto 3）；未知路径已登录 403 / 未登录 302 / API 404 JSON；禁用后下一请求 401 且会话已失效；撤销/过期后下一次访问 403；bootstrap admin 实测 `ADMIN/ACTIVE/$2a$10$/60`；无 DDL/新依赖 | 提交 `9fba81b feat: P4-3 访问控制（授权/撤销/过期/管理员边界）`；证据：`target/p4-3-acceptance.log`、`target/p4-3-full-test.log`、`target/p4-3-admin-check.txt`、`target/p4-3-static-check.txt`（均 gitignore） |
| 11 | `P4-4 加密` | 11-25 | 新增 `crypto/MasterKeyProvider`、`crypto/AesGcmObjectCipher`、`crypto/EncryptedObject`、`crypto/Sha256`；改 `storage/StorageService`（写前加密/读后解密）、`service/FileService`（明文 SHA-256 + 下载四重校验）、`dto/ApiException`（409 integrityFailure）、`application.yml`（密钥说明 + multipart 10 MB 内存阈值）、`tools/run-dev.ps1`（读用户级 `SFS_MASTER_KEY`/提示）、`docs/reviews/P4-4-审计表.md`（空签字栏）；更新台账/ai-log/CHANGELOG（**未改 `src/test/**`、`pom.xml`、`db/**`、10-spec、20-eval、intent、uml；未新增 DDL/依赖/状态码**） | **施工完成，待复核签字**：Crypto 4/4 绿；全量 **34 = 30 绿 / 4 红 / 0 error**（红仅 Audit 4）；缺 key 启动 exit 1、固定消息 1 次、无密钥值；真实 HTTP 上传 4145 → 落盘 4173（+28），hex 无 `%PDF`/marker；篡改 1 字节 → 409 + 0 明文字节，恢复后 SHA 一致；密钥/DB 口令在日志 0 命中；仓库/配置密钥字面量 0 | 提交 `feat: P4-4 文件加密与完整性`（见 `git log --oneline -1`）；证据：`target/p4-4-crypto-test.log`、`target/p4-4-full-test.log`、`target/p4-4-nokey-start.log`、`target/p4-4-manual-check.txt`、`target/p4-4-ciphertext.hex`、`target/p4-4-ciphertext.bin`（均 gitignore） |
| 12 | `P4-5 审计` | 11-25 | 新增 `audit/AuditActions`、`audit/AuditLogEntry`、`service/AuditService`、`controller/AuditController`、`mapper/AuditLogMapper`+XML、`dto/AuditLogView`/`AuditLogPageView`；改 `audit/DbAuditWriter`（REQUIRES_NEW）、`service/AuthService`（LOGOUT/PASSWORD_CHANGE + 两参兼容重载）、`service/FileService`（上传/下载/删除/拒绝）、`service/PermissionService`（授予/撤销/拒绝）、`controller/AuthController`、`controller/GlobalExceptionHandler`（413）、`dto/ApiException`（forbidden）；新建 `docs/reviews/P4-5-审计表.md`（签字栏留空）；更新台账/ai-log/CHANGELOG（**未改 `src/test/**`、`pom.xml`、`db/**`、10-spec、20-eval、intent、uml**） | **施工完成，待复核签字**：Audit 4/4；全量 **34 = 34 绿 / 0 红 / 0 error（首次全绿）**；手工探针 50/50：20 步→20 条、5 要素 20/20、27/27 行齐全、脱敏 0 命中、普通用户 403（含非法参数仍 403）、管理员查询每次 +1；无 DDL/新依赖/测试改动 | 提交 `feat: P4-5 审计日志（事件覆盖/脱敏/查询）`；证据：`target/p4-5-evidence.txt`、`target/p4-5-probe.py`、`target/p4-5-app.log`、`target/p4-5-full-test.log`（均 gitignore） |
| 13 | `P4-6 管理端` | 11-25 | 新增 `controller/AdminUserController`（`PUT` 卡面 + `PATCH` 规范同 handler）、`service/AdminUserService`（ADMIN 判定/自锁/审计/会话失效）、`dto/UpdateUserStatusRequest`；改 `mapper/UserMapper` + `resources/mapper/UserMapper.xml`（`updateStatus`、`countActiveAdmins`）；新增 `AdminUserStatusAcceptanceTest`（3 条）；建 `docs/reviews/P4-6-审计表.md`（签字栏留空）；更新台账/ai-log/CHANGELOG（**未改 `db/**`、`pom.xml`、10-spec、20-eval、intent、uml、现有测试断言**） | **施工完成，待复核签字**：新增 **3/3 绿**；全量 **39/39 绿 / 0 红 / 0 error**；禁用后 B 旧会话立即 401、`isInvalid()`、重登 401；启用后可正常登录；普通用户 403 且目标仍 ACTIVE；自锁 400 且会话保留；`USER_STATUS_CHANGE` 行含 actor/资源/结果；无 DDL、无新依赖 | 提交 `feat: P4-6 管理端账户启停（R-07 收口）`；证据：`target/p4-6-admin-test.log`、`target/p4-6-full-test.log`、`target/surefire-reports/AdminUserStatusAcceptanceTest.txt`（均 gitignore） |
| 14 | `P4-7 页面` | 11-26 | 新增 `templates/**`（login/register/files/file-detail/admin/audit/admin/users + fragments）、`static/css/app.css`、`controller/PageController`、`docs/ui-design.md`；`AdminUserController` 仅加 `GET` 列表、`AdminUserService` 仅加 `list`；只读扩展 `UserMapper.findPage/countAll`、`PermissionMapper.findActiveByFile`、`PermissionService.listActive`（复用既有 owner/ADMIN 判定）；`application.yml` 改 `check-template-location: true`；新增 `PageAcceptanceTest` 8 条；建 `docs/reviews/P4-7-审计表.md`（签字栏留空） | **复核签字通过（2026-11-26，授权代录）**：全量 **49/49**（F-1 整改 `de94adb`）；`th:utext` 0；登录页含 form + `_csrf`；未登录 `/files` 302；普通用户 `/admin/audit` 403；管理员 `/admin/users` 200 含「禁用」；XSS 文件名转义且无原始 `<img`；Edge 158 独立 64/64（P8 7 步 + NFR-04 六流程）；Firefox 施工侧 40/40；Chrome 按用户 2026-11-26 决定暂缓；F-5 2026-11-28 / F-6 2026-11-27 定时 | 提交 `feat: P4-7 页面层（Thymeleaf）`；F-1 修复 `de94adb fix: P4-7 admin users 角色判定先于分页参数`；证据：`target/review-p4-7/`、`target/review-p4-7-mvn-after-f1.log`、`target/P4-7-复核回执.txt`（均 gitignore） |
| 15 | `P4-7-fix 上传提示` | 11-26 | `templates/files.html`（R-10 原文 + `accept` + aria）、`static/css/app.css`（仅 `.upload-hint`/`.error-page`/`.error-actions`）、`PageController`（`pageError` 保留 reason；容器 413 回 `/files`）、`AppErrorController`（HTML 错误页 + 文案白名单 + 转义）、`GlobalExceptionHandler`（`Accept` 协商 HTML/JSON；401→302）、`JsonAuthenticationEntryPoint`（HTML 未登录→302）；新增 `UploadHintAndErrorNegotiationAcceptanceTest`（7 条）；建 `docs/reviews/P4-7-fix-审计表.md`（空签字栏）；更新台账/ai-log/CHANGELOG（**未改 `ContentTypeDetector`/`FileService`/`SecurityConfig`/`db`/`pom`/10-spec/20-eval/现有断言**） | **已完成（2026-11-26 签字，授权代录）**：新增 **7/7 绿**；全量 **56/56 绿 / 0 error**；真实 HTTP **19 PASS / 0 FAIL / 1 NOTE**：R-10 文案、`accept`、`.exe` 拒绝回显且列表可用、浏览器 403 HTML vs 程序 403 JSON、匿名 302/401；`ContentTypeDetector`/`FileService`/`SecurityConfig` 0 diff；遗留：浏览器 multipart `10 MB+1` 先被 CSRF 过滤（审计表 §4.2，需 CR 改安全链） | 提交 `fix: P4-7-fix 上传提示与拒绝回显`；证据：`target/p4-7-fix-live/live-evidence.txt`、`target/p4-7-fix-live.sh`、`target/surefire-reports/UploadHintAndErrorNegotiationAcceptanceTest.txt`、`docs/reviews/P4-7-fix-审计表.md` |
| 16 | `P4-cleanup-A 超限 413` | 11-26／11-27 | 新增 `docs/changes/CR-003-CSRF先手超限.md`（含 2026-11-27 F1 更正）、`security/UploadSizeGuardFilter.java`（`Content-Length > 12 MB` 或无长度的 chunked multipart 早拒绝 + HTML/JSON + `OVERSIZE` 审计）、`UploadSizeGuardAcceptanceTest`（**4 条**，含 12,582,913 B 浏览器隐藏域回归）；`application.yml` 容器 12MB/13MB（业务仍 10 MB）；`SecurityConfig` 仅 `addFilterBefore(guard, CsrfFilter.class)`；`PageController` 应用层 413 → 413 HTML、`uploadTooLarge` 审计（返工仅注释）；`AppErrorController` 仅 CRLF；`10-spec` §6.4 备注 + §6.7.7；`20-eval` TC-R09 备注；审计表 `docs/reviews/P4-cleanup-A-审计表.md` 已按返工结果更新并签字（授权代录）；更新台账/ai-log/CHANGELOG（**未改 CSRF 语义、`FileService`/`ContentTypeDetector`、`db`/`pom`、现有断言**） | **复核通过（2026-11-27 签字，授权代录）**：新增 **4/4 绿**；全量 **60/60 绿 / 0 error**；真实 HTTP **24 PASS / 0 FAIL**：浏览器 10 MB+1 → 413 HTML 无 CSRF JSON、**12,582,913 B → 413 HTML 无 CSRF JSON（F1 闭环）**、14 MB → guard 413、chunked → 413、API → 413 JSON、已登录无 `_csrf` 的 10 MB+1 → 403；审计 6 条 `FILE_UPLOAD/FILE/DENIED/OVERSIZE` + 1 条 CSRF，actor/资源/结果齐全；`AppErrorController` ignore-eol diff 为空 | 提交 `fix: P4-cleanup-A 浏览器超限 413 与审计`；证据：`target/p4-cleanup-a-live/rework-result.txt`、`target/p4-cleanup-a-live-rework.sh`、`target/full-test-2026-11-27.log`、`target/surefire-reports/UploadSizeGuardAcceptanceTest.txt`、`docs/reviews/P4-cleanup-A-审计表.md`（target 均 gitignore） |

| 17 | `P4-cleanup-B 测试补强` | 11-27 | 新增 `CleanupBTestSupport`、`CleanupBNegotiationAcceptanceTest`（B-01…B-11）、`CleanupCCryptoAcceptanceTest`（C-01…C-05/C-07/C-08）、`CleanupCRealHttpAcceptanceTest`（C-06）、`src/test/resources/P4-cleanup-B-scope-baseline.txt`（111 行 SHA-256）、`tools/check-scope-p4-cleanup-b.sh`；新建 `docs/reviews/P4-cleanup-B-审计表.md`；更新台账 §0/§1/§2/§3/§4/§5、ai-log、CHANGELOG（**未改 `src/main/**`、`db/**`、`pom.xml`、10-spec、20-eval、intent、uml、现有测试断言**） | **施工完成，待复核签字**：新增 **19/19 绿**；全量 **79/79 绿 / 0 error / 0 skipped**（60 + 19）；B-04/B-07/B-09 协商修复后全绿；B-10 直测 `uploadTooLarge` 恰好 1 条 OVERSIZE 且 guard 不双写；C-05 反射直测密钥矩阵；C-06 真实 RANDOM_PORT 10 MB 边界；`bash tools/check-scope-p4-cleanup-b.sh` → `SCOPE-GUARD: PASS`；`src/main`/`db`/`pom` 0 diff | 提交 `test: P4-cleanup-B 增强测试点全量落地`；证据：`target/surefire-reports/TEST-*.xml`（79/0/0/0）、`target/p4-cleanup-b-full-test.log`、`docs/reviews/P4-cleanup-B-审计表.md`（target 均 gitignore） |
| 18 | `P4-cleanup-C 部署态验证` | 11-27 | 新增 `tools/verify-cleanup-c.sh`、`tools/deploy-c1.sh`、`tools/logback-c1.xml`、`tools/logback-c3.xml`、`tools/c2-browser.js`；新建 `docs/reviews/P4-cleanup-C-审计表.md`、`docs/reviews/evidence/P4-cleanup-C/**`；更新台账 §0/§1/§2/§3/§4/§5、ai-log、CHANGELOG（**未改 `src/main/**`、`db/**`、`pom.xml`、10-spec、20-eval、intent、uml、现有测试断言**） | **施工完成，待复核签字**：C-1 5/5（exit 1、冻结 1 次、0 栈帧/路径/key）；C-2 Edge 158 headless → 403 冻结 DOM（无 JSON/storageKey/路径，附截图/源码/access log）；C-3 `logs/sfs.log` 1MB×3、4 文件 19910 行、0 命中；全量 **82/82 绿 / 0 error**；`src/main` 0 diff | 提交 `test: P4-cleanup-C 部署态验证三关`；证据：`docs/reviews/P4-cleanup-C-审计表.md`、`docs/reviews/evidence/P4-cleanup-C/`、`target/p4-cleanup-c-full-test.log`（target gitignore） |

| 19 | `P5 渗透` | 11-28 | 新增 `docs/evidence/**`（S-01…S-13、raw、NFR、F-5/F-6、缺陷、审计注入）、`src/test/**` 7 条（AuditFailOpenTest 4、AuditFailOpenAcceptanceTest 1、AuditAuthFailClosedTest 1、AuditCommitOrderAcceptanceTest 1）、`tools/p5-lab.sh`、`tools/bench/loadgen.py`、`tools/verify-cleanup-c-fix.sh`；改 `src/main/resources/logback-spring.xml`（**仅 P5-0 C-fix**）、`src/test/resources/P4-cleanup-B-scope-baseline.txt`（仅 logback 一行哈希）、台账/ai-log/CHANGELOG、`docs/reviews/P5-审计表.md`（空签字栏）；**未改其他业务代码、db、pom、10-spec、20-eval、intent、uml、现有断言** | **施工完成，待复核**：13/13 证据；NFR-01 2965 请求 0 失败/0 5xx（p95 上传 210/下载 199/浏览 9 ms）；NFR-02 列表 6.2/登录 146/10MB 220 ms；全量 **89/89 绿**；C-fix 5/5 + 正常启动；C-1 PASS；F-5 265/710/12/4882 → 0；缺陷 D-01 | 提交 `test: P5 渗透与性能基线`；证据：`docs/evidence/**`、`docs/reviews/evidence/P4-cleanup-C-fix/**`、`target/surefire-reports/TEST-*.xml` |
### 2.1 P3 架构评审记录（2026-11-24）

**一句话结论**：分层骨架成立——`web → service → mapper` 单向，`crypto/storage` 不依赖 Web，依赖注入与包边界可作为 P4 的填充底座；但包命名、异常覆盖、临时安全链与数据源默认值须在 P4-① 前收口。

| # | 需要改的点 | 现状 | 处理时点 |
|---|---|---|---|
| 1 | 包名 `web/` 与 10-spec §8.1 的 `controller/`（spec 另列 `dto/`）不一致 | **已收口**：总会话把 `web/` 拆成 `controller/` + `dto/`（`ApiError` 进 dto，其余入口类进 controller） | 已完成（11-24），未动 spec，无需 CR |
| 2 | 统一异常仅兜底 500；400 文案与 409/413/429 未逐条落 | `GlobalExceptionHandler` 只处理 `Exception`；`/error` 按状态映射 | **P4-① 已补 400/429**（`ApiException` + 冻结正文；CSRF 403 也走统一体）；P4-② 补 409/413 |
| 3 | `SecurityConfig` 是 P3 临时链（`permitAll`，关闭 formLogin/httpBasic） | 任何 `/api/**` 当前返回 404（测试红符合预期） | **P4-① 已替换**为会话+CSRF+入口点+`Cache-Control: no-store` 的真实链，P3 安全头保留 |
| 4 | 数据源 URL/username 有本地默认，password 默认空 | 为"P3 可空值启动"；与 10-spec §8.2"必填"不一致 | **P4-① 已移除默认值**，URL/username/password 三项必填 |
| 5 | MyBatis 尚无 Mapper，启动告警 `No MyBatis mapper was found` | 空包占位，`mapper-locations` 无文件（不报错） | **P4-① 首个 Mapper 已落地**（`UserMapper` XML + `#{}` 绑定），告警消失 |
| 6 | 日志白名单只落在 pattern；`event_code/actor/resource/...` 尚无人填 | 结构化 MDC 字段当前为空 | **P4-⑤ 部分闭环**：审计字段已由 `AuditService` 统一落库（DB 九列）；应用日志 MDC 仍未填。按 §5.6“审计与业务日志分离”，不把审计全量字段复制进应用日志；排障需 `event_code/http_status` 时 P6 再补，报告不声称“结构化日志已全填” |

> 已验证：安全响应头（`nosniff`/`DENY`/CSP/`no-referrer`/Permissions-Policy）在 8080 响应上齐全；`logs/app.log` 无 Boot 生成口令。

### 2.2 P4-① 认证：AI 预审记录（**非审批**，签字权在人）

**预审结论**：认证判定逻辑正确——锁定/计数/会话/CSRF/审计的位置都对，`changeSessionId` 在存上下文之前，未知用户名走同一套 429 节奏，审计失败不影响登录结果。**这只能算技术预审，正式审批以 `docs/reviews/P4-1-认证审计表.md` 的人工签字为准。**

**复核遗留（不阻断 P4-②，但必须在对应阶段闭环）**：

| # | 观察 | 影响 | 闭环时点 |
|---|---|---|---|
| A | 未知用户名不跑 BCrypt，响应一致但**耗时不同** | 理论上可做时序枚举 | **P4-③/P4-⑤ 未处理**（P4-⑤ 聚焦审计）；**P5 前补一次 dummy hash**；报告不得声称"抗时序枚举" |
| B | CSRF token 登录后未轮换（Session id 已轮换） | 影响很小 | 可选，P4-③ 一并处理 |
| C | `/login` 页面不存在，页面 302 后落到 404 | P8 演示无法进行 | **新增 P4-⑦ 页面卡**（Thymeleaf，见 §2.4 A8），P7 前必须完成 |
| D | 会话里的 principal 是登录时快照，管理员禁用后已登录会话仍有效 | 违反 R-07"下次请求生效" | **已闭环（P4-③）**：`requireCurrentUser` 每请求查 `users.status`；非 ACTIVE → 401 + `invalidateAll` 该用户全部会话 |
| E | 测试用户与审计行写进真实库且不清理 | 影响 P5 证据整洁度 | P5 前建独立测试库或用清理脚本 |
| F | `anyRequest().permitAll()` 默认放行未知路径 | 新增页面时容易漏保护 | **已改默认拒绝（P4-②）**：改为 `.anyRequest().denyAll()`，公开路径显式白名单；认证判定未动。**未知路由口径已闭环（P4-③ CR-002）**：非 API 未知路径已登录 403 / 未登录 302；API 未知路径 404 JSON |
| G | **R-1 竞态**：旧口令登录可在“改密→批量失效”之后登记会话（需旧口令 + 约 100 ms 窗口） | 违背 R-06 意图 | **已修（P4-1-fix，待复核签字）**：epoch + 同一把用户锁，旧结果 401 |
| H | **R-2 竞态**：`register` 与 `invalidateAll` 非原子，可能产生孤立 Map 与会话逃逸 | 会话逃逸 + 泄漏 | **已修（P4-1-fix）**：同锁 + 先失效后移除 |
| I | **R-3 用户名截断**：登录 `truncate(32)` 后查库，与注册“超长 400”不对称 | 当前无跨账户碰撞，但放宽长度即变真碰撞 | **已修（P4-1-fix）**：查库不截断，>32 直接 401 |

---

### 2.3 P4-④ 复核：增强测试点（8 条，P4-⑤/P5 闭环）

| # | 测试点 | 覆盖 | 时点 |
|---|---|---|---|
| 1 | 密文/DB nonce 绑定：对象前 12B = files.nonce；长度 = 明文 + 28；前 16B ≠ `%PDF` | 原 #1/#6 | P5 |
| 2 | 分位置篡改：nonce / 中段 / tag 各翻 1 字节 → 均 409 + 0 文件字节 | 原 #2 | P5 |
| 3 | 摘要/长度分支：改 files.sha256、size_bytes → 409；恢复后 200 | 原 #10 | P5 |
| 4 | 缺对象自动化：删对象后下载 500 固定体、无路径 | 手工补测 | P5 |
| 5 | 密钥矩阵：缺失 / 空白 / 非法 Base64 / 31B / 33B → exit 1 + 固定消息 1 次 | 配置健壮性 | P5 |
| 6 | 真实 10 MB 边界（RANDOM_PORT）：10 MB 整 201、+1 413；检查无明文残留 | 原 #6 | P5 |
| 7 | 脱敏回归：上传/下载/篡改/缺对象日志与响应，key/口令/storageKey/marker 0 命中 | 原 #7 | **P4-⑤ 已闭环**（审计行 + 查询响应 + 应用日志四路 0 命中）；余项 P5 |
| 8 | nonce 唯一性 1000 次（单测或探针） | 原 #8 | P5 |

> 来源：P4-④ 复核回执 `【增加可靠的测试点】`；P4-⑤ 起回执强制包含该段（≤8 条）。
> P4-⑤ 已闭环 #7（脱敏回归）；#4“缺对象”的审计侧已覆盖（`INTEGRITY_FAILURE/OBJECT_MISSING`），500 固定体与其余 6 条留 P5。
>
> **P5 状态：8/8 全部闭环**（含 #7 的余项）。逐条“测试点 → 测试方法 → 证据”见 [docs/evidence/F-6-crypto-matrix.md](evidence/F-6-crypto-matrix.md)；复跑 `-Dtest=CleanupCCryptoAcceptanceTest,CleanupCRealHttpAcceptanceTest`。

---

### 2.4 累积待办（按阶段排期，P5 起逐项销账）

| 项 | 内容 | 计划时点 |
|---|---|---|
| B1 | `Content-Disposition` 用 RFC 2047 编码词，非 ASCII 回退 | **P5 未触发**：S-05/S-06 用的均为 ASCII 文件名，未产生非 ASCII 下载头；保留到 P6 报告边界（不称“已验证”） |
| B2 | zip 只读本地头，未校验中央目录 | **P5 评估完成**：仅影响“zip 内条目数与解压上限”的早拒绝，不构成写入路径风险；维持低风险观察（`defects.md` §三） |
| B3 | 相对 `sfs.storage.root` 下 multipart location 落到容器 temp | **P5 实测**：`--sfs.storage.root=target/p5-storage` 全程可用，tmp 残留 0（S-06/S-12）；容器 temp 落点未单测，保留观察 |
| A1 | `USER_STATUS_CHANGE` 无调用点（缺“管理员启停账户”接口） | **已闭环（P4-⑥）**：`PUT/PATCH /api/admin/users/{id}/status`；成功/业务拒绝写 `USER_STATUS_CHANGE`，非 ADMIN 写 `ACCESS_DENIED/ROLE_DENIED`；禁用即失效全部会话 |
| A2 | `AuditLogMapper.java` 超出 P4-⑤ 卡面清单 | **已闭环（P5 记账）**：`AuditLogMapper.java` 为只读 Mapper 接口（仅 SELECT/分页），已在 P4-cleanup-B 审计表 §五 与本节追认白名单 |
| A3 | `REQUIRES_NEW` 下 20 并发连接池 / 成功审计先于业务提交 | **已闭环（P5）**：`AuditCommitOrderAcceptanceTest` 证明 409 回滚后 `INTEGRITY_FAILURE` 仍提交；NFR-01 20 并发 600 s 0 失败、无连接池耗尽；注入结论见 `docs/evidence/P5-audit-fault-injection.md` |
| A4 | 40 次 CSRF、DIGEST_MISMATCH、并发未自动化 | **部分闭环（P5）**：并发已脚本化（`tools/bench/loadgen.py`）；DIGEST 分支由 `CleanupCCryptoAcceptanceTest#c03` 自动化；**40 次 CSRF 连打仍未自动化**，以 S-04 手工矩阵替代，保留到 P6 |
| A5 | 测试数据 824 files / 922 users 未隔离 | **已闭环（P5）**：`720de88` 首清（3481/3205/228/11403 → 0），P5 收尾二次清理（265/710/12/4882 → 0，对象 461 → 0，回收 ≈2 GB），见 `docs/evidence/F-5-cleanup.md` |
| A6 | `forkCount=0` 写死在 pom | **P7 前**迁到 tools/mvn 或 profile |
| A7 | epoch / registry / throttle 均为进程内，仅单实例 | P7 报告写明边界 |
| A8 | **页面层缺失**：`/login`、文件列表、审计页（Thymeleaf）尚未实现；演示与 XSS/CSRF 渗透都依赖页面 | **已闭环（P4-⑦ 签字 2026-11-26，授权代录）**：6 页 + `PageController` + CSRF + `GET /api/admin/users`；全量 49/49；Edge 独立 64/64、Firefox 施工侧 40/40；`th:utext` 0 |

---

## 3. 待你签字（不签不许往下走）

| # | 事项 | 为什么必须人定 | 状态 |
|---|---|---|---|
| 1 | JDK 选 Temurin 21 LTS 还是沿用 Oracle 24 | 影响 `pom.xml`、报告 3.2、是否能用 Lombok | **已定：Temurin 21 LTS**（11-23） |
| 2 | 安装软件 / 改环境变量 / 启服务 | 动系统，不可轻易回滚 | **改为：用户跑脚本装到工程内 `.tools/`**（11-23） |
| 3 | 建库建账号（DDL）、生成 `SFS_MASTER_KEY` | 数据与密钥，须人工主导 | **DDL 已完成**（11-23，`select 1` 通过）；**`SFS_MASTER_KEY` 已由人工生成并 `setx` 到用户级**（2026-11-25，44 字符 Base64，仓库/配置 0 字面量） |
| 4 | 认证/授权核心逻辑的实现方案 | 写错等于没做安全 | **已签字通过**（2026-11-25，开发者授权 + AI 代录）：[审计表](reviews/P4-1-认证审计表.md) §二 11 条、§三 6 项决定 |
| 5 | 新增/升级依赖 | 供应链风险 | **P3 已批准 4 个**：security / thymeleaf（版本交 parent）、mybatis-spring-boot-starter **3.0.5**（11-24 现查 Maven Central：latest 4.1.0 属 Boot 4 线，3.x 最新为 3.0.5）、mysql-connector-j（runtime，版本交 parent）。实际解析：mybatis 3.5.19 / mybatis-spring 3.0.5 / mysql-connector-j 9.7.0，各单版本 |
| 6 | 改测试以迁就实现 | 等于自己发合格证 | 未到 |
| 7 | 执行 `db/V1__create_core_tables.sql`（建 4 张业务表） | 结构变更，须人工执行或明确授权 | **已执行**（11-23 22:58，`SHOW TABLES` 见 4 表） |
| 8 | `forkCount=0` 写进 pom（沙箱不能 fork 子进程） | 影响交付工程在老师机器上的测试行为 | 已接受；**P7 前迁到 tools/mvn 或 profile** |
| 9 | P4-1-fix 认证竞态与截断修复 | 改认证核心判定（登录/改密/会话） | **已签字通过**（2026-11-25）：[审计表](reviews/P4-1-fix-审计表.md) §二逐项通过、§五已签；复核实测 29 = 9 绿 / 20 红 / 0 error，并发 150/150 旧会话 401、改密后 0 个新会话，32 字符 200 / 33+ 字符 401 |
| 10 | P4-② 文件管理签字 | 上传/下载/删除与存储路径是核心安全行为 | **已签通过（2026-11-25）**：[审计表](reviews/P4-2-审计表.md)；A1 定 **A**（保留默认拒绝，未知路由 403/302）；P4-③ 第一项以 CR 修订 10-spec §3.2、TC-R11、P3 验收并加测试 |
| 11 | P4-③ 访问控制签字 | 授权/撤销/过期/管理员边界是核心安全判定 | **已签通过（2026-11-25，授权代录）**：[审计表](reviews/P4-3-审计表.md)；修复 `06d140e`；Acl 7/7、全量 34 = 27 绿 / 7 红 / 0 error |
| 12 | P4-④ 文件安全签字 | 主密钥加载、nonce、落盘格式、篡改检测与 SHA-256 是核心安全判定 | **已签通过（2026-11-25，授权代录）**：[P4-4-审计表](reviews/P4-4-审计表.md)；回执 `target/P4-4-复核回执.txt`；Crypto 4/4、全量 34 = 30 绿 / 4 红 / 0 error；增加可靠的测试点见回执 |
| 13 | P4-⑤ 审计日志签字 | 审计覆盖、脱敏、查询留痕是 R-27/R-33/R-34/TC-S10 的验收判定 | **已签通过（2026-11-25，授权代录）**：[P4-5-审计表](reviews/P4-5-审计表.md)；Audit 6/6、全量 36/36；F-1/F-2 修复复验；回执 `target/P4-5-复核回执.txt` |
| 14 | P4-⑥ 管理端账户启停签字 | 启停接口、自锁保护与 `USER_STATUS_CHANGE` 审计是 R-07 的验收判定 | **已签通过（2026-11-26，授权代录）**：[P4-6-审计表](reviews/P4-6-审计表.md)；新增 last-admin 单测后全量 **40/40**；L1–L3 闭环、L4–L7 定时点/接受；回执 `target/P4-6-复核回执.txt` |
| 15 | P4-⑦ 页面层签字 | Thymeleaf 页面是 P8 演示与 P5 XSS/CSRF 渗透的入口；CSRF/转义/权限边界必须在页面上可验证 | **已签通过（2026-11-26，授权代录）**：[P4-7-审计表](reviews/P4-7-审计表.md)；全量 49/49（F-1 整改 `de94adb`）；Edge 64/64；Firefox 施工证据；Chrome 按用户决定暂缓；F-5/F-6 定时；回执 `target/P4-7-复核回执.txt` |
| 16 | P4-cleanup-B 增强测试签字 | test-only，但新增 19 条编号测试的“测试点→测试名→结果”映射与未覆盖项必须人工确认，避免把降级验证当“已验证” | **已签通过（2026-11-27，授权代录）**：[审计表](reviews/P4-cleanup-B-审计表.md)、[复核文档](reviews/P4-cleanup-B-复核.md)；返工后新增 22/22、全量 82/82、`src/main` 0 diff；C-05 JUnit 真实进程用例+启动脚本、B-07 真实 HTTP 页面、C-07 审计事件+canary 已补；剩余 C-05 容器/OS 日志层、B-07 非浏览器 DOM、C-07 非宿主机日志三条验证边界，修复节点 2026-12-04 18:00 前；回执 `target/P4-cleanup-B-复核回执.txt` |
| 17 | P4-cleanup-C 部署态三关签字（C-05 容器/OS 日志、B-07 浏览器 DOM、C-07 宿主机滚动日志） | 这三项决定报告里能不能写“已验证”；写错等于夸大声称 | **已签通过（2026-11-27，授权代录）**：[审计表](reviews/P4-cleanup-C-审计表.md)、[复核报告](reviews/P4-cleanup-C-复核报告.md)；C-1 5/5（独立 JVM，中台复跑 PASS）、C-2 Edge 158 403 DOM（截图 SHA-256 一致）、C-3 4 文件 19910 行 0 命中、全量 82/82；Docker/Chrome/24h 未覆盖已披露 |
| 18 | P4-cleanup-C-fix 产品默认 logback 脱敏 | 产品默认启动失败仍打完整堆栈 + `jar:nested:/D:/...` 绝对路径；报告若写“日志已脱敏”就必须先关掉 | **已签通过（2026-11-28，授权代录，随 P5 一并复核）**：5 类非法 key → exit 1 / 冻结消息 1 次 / 0 栈帧 / 0 盘符与 `jar:nested` / key 0 命中；正常启动结构字段 11 行；`bash tools/verify-cleanup-c.sh c1` 仍 PASS；证据 `docs/reviews/evidence/P4-cleanup-C-fix/default/summary.tsv`；[审计表](reviews/P4-cleanup-C-fix-审计表.md) |
| 19 | C4：D-01 认证审计非 fail-open | P5 失败注入发现：AuditWriter 抛异常时合法登录 500（fail-open 只包了 AuditService 一半） | **并入 P6-0**（不单开复查轮次）：修后 90 绿 + “审计抛异常仍 200”回归 |
| 19 | P5 安全渗透与性能基线签字 | 13 条攻击面、NFR-01/02 数字与“失败也要留痕”决定报告能否写“已验证”；写错等于夸大声称 | **已签通过（2026-11-28，授权代录）**：[审计表](reviews/P5-审计表.md)、[复核报告](reviews/P5-复核报告.md)、[回执](reviews/P5-复核回执.md)；22 项全 ✅（C1–C3 补正后）、全量 89/89、8 条证据复现、NFR 量级一致、C-fix 5/5；遗留 C4（D-01）与 C5（数字同步） |

---

## 4. 下一步（最多 3 条，按顺序）

> P5 已签字（2026-11-28，授权代录），回执 `docs/reviews/P5-复核回执.md`；下一步 C4 与 P6。

1. **开 P6 施工会话**（§4.6）。首小时 **P6-0 = D-01**：`AuthService` 审计调用改走已有 fail-open 路径（或等价 try/catch），审计写失败时合法登录 200 + 告警，不得 500；补“审计抛异常仍 200”回归；全量 **90 绿**
2. P6 主体：度量（覆盖率/通过率/缺陷/返工/签字次数）→ `docs/evidence/P6-metrics.md` → 报告 8.5 逐行回填（34 R / 8 NFR / 13 S 一个不漏）+ 8.6 四例素材
3. P7：报告正文 + PPT + README + 打包（`学号_姓名.zip`）；打包前删 `target/`、`.git/`、日志；A6 forkCount 在 P7 处理

---

## 5. 变更记录

| 日期 | 变更 |
|---|---|
| 11-23 | 建立台账；确定"一步一会话，本会话只做汇总与发卡"的推进方式 |
| 11-23 | 定 JDK：Temurin 21 LTS（不沿用 Oracle 24，避免 Lombok/字节码工具兼容问题） |
| 11-23 | 实测沙箱只可写工程目录（`~/.m2`、`C:\dev`、`%LOCALAPPDATA%` 均 Permission denied）→ 工具链改用工程内 `.tools/`，Maven 仓库用 `.m2repo/`，并提供 `tools/mvn` 包装 |
| 11-23 | P0 工程侧落地：`.gitignore`、最小 `pom.xml`（Boot 3.5.16 / compiler release 21 / 暂不加 spring-boot-maven-plugin）、`db/00-init.sql`（建库 `secure_file_db` + `sfs_app` 随机口令，未执行）；`mvn -q -DskipTests package` BUILD SUCCESS；首次提交 |
| 11-23 | 验收 3/4 绿；`sfs_app` 空口令登录 1045，等用户执行 DDL 后补最后一条（MySQL96 已由用户启动，3306 监听中） |
| 11-23 | **P0 验收 4/4 全绿**：用户执行 `db/00-init.sql` 后，`mysql -u sfs_app -p -e "select 1"` 返回 `1`；P0 状态置「已完成」，转 P1 |
| 11-23 | 总会话复核 P0：`tools/mvn -q -DskipTests package` 实跑 BUILD SUCCESS、`git log` 2 条且工作区干净、MySQL96 RUNNING —— 交接块属实；出 P1 开局卡 |
| 11-23 | P1 产出 `docs/00-intent.md`：意图 G1–G3 / 34 条功能需求 / 8 条非功能需求 / S-01…S-13 威胁建模 / 34+13 行追溯矩阵；自检 34/34 可回答 |
| 11-23 | P1 自检：禁用词 0 命中；R 表与 §5 编号 34=34 顺序一致；S-01…S-10 与 02 文档 P5 清单编号同序；8 张表无裂行；文档中 0 处表结构/类名/接口路径 |
| 11-23 | 总会话复核 P1：计数（34 R / 13 S / 8 NFR）与禁用词属实；**修正 3 处**：MySQL 8→9.6（§1.4、NFR-07）、NFR-06 增"配置与路由注册除外"、新增 §7.5「非所有者的不存在也返回 403」（防存在性枚举）；P1 置「已完成」，出 P2 卡 |
| 11-23 | 补充 UML：5 张图（用例/部署/类/登录时序/下载时序）落在 `docs/uml/`，PlantUML 内置 jdot 渲染，免装 Graphviz；实测重渲染通过 |
| 11-23 | 复核 01/02/03：修正 MySQL96 状态（Stopped→RUNNING）、建库状态（待执行→已完成）、`.m2`→`.m2repo`、§9 门禁分层、角色数 3→2、包图升必做补架构图缺口、P2.5 类图待与 DDL 对齐；00-intent 增 §7.6 锁定态不泄露账号存在 |
| 11-23 | 会话收敛：结束并行会话，状态统一到本台账；`HANDOFF.md` 降级为归档快照（顶部已加横幅） |
| 11-23 | 复核 HANDOFF：修正 CHANGELOG 0.1.0 把 4 张业务表写进 `00-init.sql` 的错误；`db/README` 的 V1__ 由 "P3 待建" 改为 "P2 产出、待执行" |
| 11-23 | P2 卡更新：纳入 `db/V1__create_core_tables.sql`（与 10-spec 同源）、类图对齐 DDL、同步 CHANGELOG；P2 依赖仍只加 web+test |
| 11-23 | **P2 产出落地**：`docs/10-spec.md`（4 表 DDL / 17 个 API + 6 个页面路由 / 错误码 / AES-GCM / 审计白名单 / R 映射 34 行 / NFR-01 20 会话=5+5+10）、`db/V1__create_core_tables.sql`（头部三要素）、`docs/20-eval-cases.md`（47 条）、`.ai/skills/java-secure-file-system.md`（6 段 6 红线各带反例） |
| 11-23 | P2 测试骨架：`SfsApplication`（≤10 行）+ 5 类 26 @Test（MockMvc 打 10-spec 接口）；首次 `tools/mvn -q test` 因沙箱无法 fork 子进程（`CreatePipe error=5`）与 Mockito inline attach 失败，改为 Surefire `forkCount=0` + `mockito-extensions/org.mockito.plugins.MockMaker=mock-maker-subclass`（构建/测试资源适配，不新增依赖） |
| 11-23 | P2 测试结果：编译成功，`Tests run: 26, Failures: 26, Errors: 0, Skipped: 0`；全部因接口未实现返回 404/401，属预期"先红" |
| 11-23 | P2 自检：自检脚本输出 59 OK / 0 ERR；10-spec 附录 R 表 34 行连续无空行；20-eval 47 条唯一；skill 6 段/6 红线；冻结数字 10 MB/20/5/5 分钟/30 分钟/1000 次全命中；`db/V1__` 4 张 CREATE TABLE 与 10-spec 逐字一致；密钥/口令字面量 grep 0 命中 |
| 11-23 | P2 类图对齐：`docs/uml/03-class.puml` 按 DDL 补 `nonce/sizeBytes/actorName/resourceType/sourceIp/userAgent/reasonCode/grantedBy/timestamps`，删 `encrypted/failCount` 等旧字段；重渲染 `out/类图.png` 通过（1079×781，中文正常） |
| 11-23 | P2 待办转移：`db/V1__` 已产出、待用户执行；`SFS_MASTER_KEY` 仍待 P3/P4 由用户生成；P3 依赖（security/thymeleaf/mybatis/mysql-connector-j）需另行批准 |
| 11-23 | **P2 复核通过**：实跑 `clean test` 26/26 红 0 error；18 files 且路径全在允许清单；DDL 4 表与 spec 逐字段 identical；TC 34+13；skill 6 段 6 红线；密钥字面量 0；P2 置「已完成」 |
| 11-23 | 签字项记录：接受 `forkCount=0`（P7 前迁出 pom）、接受 Mockito subclass MockMaker、接受 DDL 未执行（P4-① 前补）、接受密钥未生成（P4-④ 前补）；出 P3 卡 |
| 11-23 22:58 | V1 迁移执行成功：`secure_file_db` 下 4 张表（users/files/file_permissions/audit_logs）已建，P4-① 前置解除 |
| 11-24 14:19 | **P3 依赖**：现查 Maven Central（metadata.xml）——mybatis-spring-boot-starter latest 4.1.0（Boot 4 线），3.x 最新 **3.0.5**；按 Boot 3.5.16 选 3.0.5，实际解析 mybatis 3.5.19 / mybatis-spring 3.0.5 / mysql-connector-j 9.7.0 |
| 11-24 14:21 | **P3 骨架**：9 个分层包 + `HealthController`/`GlobalExceptionHandler`/`AppErrorController`/P3 临时 `SecurityConfig`；`application.yml`（8080、`${SPRING_DATASOURCE_*}`、Hikari 20、multipart 10 MB、错误不外泄）、`application-dev.yml`、`logback-spring.xml`（白名单字段 + `logs/app.log` 滚动） |
| 11-24 14:25 | P3 自测发现并修复 3 处：① `/api/**` 未知路由误走 HTML → 用 `ERROR_REQUEST_URI` 判定；② Boot 自动生成默认用户并把口令写日志 → 排除 `UserDetailsServiceAutoConfiguration`；③ Thymeleaf 缺模板目录告警 → P3 `check-template-location=false` |
| 11-24 14:29 | 8080 被外部 Apache/Debian **DVWA** 占用（Docker 发布端口，沙箱 `netstat` 不可见、Docker 访问被拒）；经用户释放后，用默认配置在 8080 复验通过，未改端口 |
| 11-24 14:32 | **P3 验收 6/6 全绿**：8080 `/health` 200 `{"status":"UP"}`；jar `Main-Class=JarLauncher`；`test` 26/26 红 0 error；`/no-such-page` 404 无堆栈；mybatis 单版本；密钥/口令字面量 0。架构评审记入 §2.1 |
| 11-24 | **P3 复核通过**：实跑 jar → `/health` 200、`/api/no-such` 404 JSON、页面 404 无堆栈、安全头齐全；`clean test` 26/26 红 0 error；依赖树 mybatis 单版本；评审 6 点见 §2.1 |
| 11-24 | P3 命名收口：`web/` → `controller/` + `dto/`（对齐 10-spec §8.1 与 skill §4.1），重命名后重新验证 `/health`、404、26 红全部通过 |
| 11-24 | P3 复核通过并置「已完成」；命名收口 `web/`→`controller/`+`dto/`（对齐 10-spec §8.1），重验证 200/404/26 红全过 |
| 11-24 | **P4-① 实现**：真实安全链（会话+CSRF+401/302）、`AuthService`、`UserMapper` XML、BCrypt 10、5 次锁 5 分钟、不存在用户名同样计数、登录换 Session id、改密失效全部会话、最小登录审计；数据源三项改必填 |
| 11-24 | P4-① 测试：`AuthAcceptanceTest` 6/6 绿；`tools/mvn -q test` 26 条 = 6 绿 / 20 红 / 0 error；手工 TC-S11 两类失败 401 与 429 逐字节相同；Session id 前后不同；`/health` 200；审计登录事件抽检合规、hash 全 `$2a$10$`；口令/密钥字面量 0 |
| 11-24 | P4-① 记入待验收：认证判定属审批清单 #1，等总会话逐行复核；新增临时 `GET /api/files` 空列表以满足认证用例第 1 条，P4-② 替换 |
| 11-24 | **P4-① 复核通过（审批 #1）**：逐行读 `AuthService`/`SecurityConfig`/`SessionAuthManager`/`LoginThrottle`/`ActiveSessionRegistry`；实跑启动探针确认 401 JSON、页面 302、CSRF 403 带 JSON 体、Cookie HttpOnly+SameSite=Lax；测试 6 绿由 surefire 报告与源码交叉核对 |
| 11-24 | 认证遗留 6 项登记为 §2.2；新增规划 **P4-⑥ 页面（Thymeleaf）**：当前无 `/login` 页，302 后落 404，P8 演示无法进行，P7 前必须补（后因 P4-⑥ 被管理端启停占用，页面卡编号改为 **P4-⑦**，见 §2.4 A8） |
| 11-24 | **流程偏差 #7（AI 越权签字）**：总会话把"技术复核"当成了"审批签字"，自行把 P4-① 置「已完成」。已回退为「待你签字」，并新增 `docs/reviews/P4-1-认证审计表.md`。教训：审批清单第 1 条的签字人只能是人，AI 只能预审；报告 5.6 可用此例 |
| 11-24 | **流程调整**：P4-② 起“施工 → 复核窗口 → 中台”，复核不再经过中台；P4-① 为例外，沿用现有审计表签字流程。规则写入 `00-kickoff.md` §3（角色、复核包、复核回执、写权限） |
| 11-24 | 用户确认：把 R-1/R-2/R-3 合成 P4-1-fix 一次修，修完直接进复核窗口；中台退出技术判定 |
| 11-24 21:2x | **P4-1-fix 红测试**：TC-R06b（旧口令结果在改密后 `signIn`）、TC-R02b（32 字符账号 + 额外字符别名）、TC-R02c（register/invalidateAll 并发）；脚手架下实跑 2 unit + 1 acceptance 全失败、0 error |
| 11-24 21:4x | **P4-1-fix 实现**：新增 `SessionEpochRegistry`（normalized username → AtomicLong，256 条带锁）与 `AuthResult`；登录先读 epoch 再查未截断用户名；>32 直接 401；改密 update 后 bump；`signIn` 锁内比对 epoch，失败不建会话/不写上下文；register/invalidateAll 同锁且先失效后移除 |
| 11-24 21:4x | P4-1-fix 测试：3 条新测试 3/3 绿；全量 29 = **9 绿 / 20 红 / 0 error**，原 26 条结果不变 |
| 11-24 21:4x | P4-1-fix 手工：200 次旧口令并发登录 × 同时改密 → 152 个会话全部 401（`max_start=0.130s`、`max_latency=0.047s`、0 个改密后会话）；33 字符别名 401、32 字符本人 200；无 DDL / 新依赖 / 新状态码 |
| 11-24 21:5x | P4-1-fix 收尾：新建审计表、更新台账 §0/§1/§2、ai-log、CHANGELOG；提交 `fix: P4-1 认证竞态与用户名截断`；等复核窗口签字 |
| 11-25 | **P4-1-fix 复核签字通过**（commit `7062278`）：29 条 = 9 绿 / 20 红 / 0 error；并发 150 个旧口令会话改密后全 401、改密后新建 0；32 字符 200 / 33+ 401；无 DDL/新依赖/新状态码。P4-② 开工 |
| 11-25 | **P4-① 签字完成**（开发者授权、AI 代录）：审计表 §二 11 条、§三 6 项按建议；P4-① 置「已完成」。代录实况已写入审计表，报告 5.6 按“独立复核 + 授权确认”表述 |
| 11-25 | **P4-② 实现**：`StorageService`（`objects/ab/cd/<64hex>`、根内规范化断言、tmp 原子移动、拒绝 Web 根）、`SafeFileName`（NUL/分隔符/上跳/绝对路径/保留名/结尾空格点一律拒绝）、`ContentTypeDetector`（pdf/png/jpg/jpeg/docx/zip/txt/csv 内容优先，docx/zip 防 bomb）、`FileRecord`/`FileMapper` XML/`FileService`/`FileController`；`SecurityConfig` 改默认拒绝；`GlobalExceptionHandler` 补 413；`.gitignore` 的 `storage/` 修为 `/storage/`（原规则把 `com/sfs/storage` 整个包忽略，P3 的该包 package-info 实际未入库） |
| 11-25 | P4-② 首次实跑：4 条上传 500；根因是测试 `@BeforeEach` 删整个存储根后 `StorageService` 缓存的 `tmp/` 不存在；修复为写入前 `createDirectories(temp)`（不改测试）。随后 `FileAcceptanceTest` **6/6 绿** |
| 11-25 | P4-② 全量：`tools/mvn -q test` → **29 = 16 绿 / 13 红 / 0 error**。卡面 26/12/14 为旧计数：P4-1-fix 增 3 条；`CryptoAcceptanceTest.downloadMatchesUploadedSha256` 因下载字节实现自然转绿。13 红 = Acl 6 + Audit 4 + Crypto 3（加密/篡改/nonce 仍红） |
| 11-25 | P4-② 边界验证：10 MB 整通过（`target/` 内一次性探针，跑完删除，不改 `src/test/**`）、10 MB+1 → 413、被拒上传 `objects/` 不变、详情仅 6 字段；`FileMapper.xml` `${}` 0 处 |
| 11-25 | **交接格式收紧**：复核包/回执改为固定键值（卡号/commit/命令/证据…），中台先跑 `tools/check-handoff.ps1` 再记账；缺字段、结论非枚举、卡号不符一律退回，不产生台账变更 |
| 11-25 10:12 | **P4-② 复核修复**：真实 HTTP 18080 发现 10 MB+1 的 413 正文为空（`DefaultHandlerExceptionResolver` 绕过 `@RestControllerAdvice`）；`application.yml` 加 `spring.servlet.multipart.resolve-lazily: true`。真实 HTTP 复验：10 MB → 201；10 MB+1 → 413 + `{"code":"PAYLOAD_TOO_LARGE","message":"文件超过 10 MB 限制"}` + `Content-Type: application/json;charset=UTF-8`；`objects/` 1→1；下载 SHA 一致；File 6/6；全量 29 = 16 绿 / 13 红 / 0 error。证据：`target/review-fix-app.log`、`target/review-fix-file-test.log`、`target/review-fix-full-test.log` |
| 11-25 | **复核强制出文档 + 禁止自签**：复核卡必须产出 `docs/reviews/<卡号>-审计表.md`（签字栏留空 + 技术结论）；回执新增 `审计表：`/`授权：` 字段；`check-handoff.ps1` 校验“审计表已勾 ☑ 通过、签字人非 AI、授权逐字引用” |
| 11-25 | **P4-② 复核签字通过**（`ad48232`）：File 6/6、全量 29 = 16 绿 / 13 红 / 0 error；413 正文由 `93b983f` 修复；A1 定 A（未知路径保留默认拒绝，403/302），转 P4-③ 以 CR-002 修订 spec/eval/P3 验收 |
| 11-25 10:40 | **P4-③ 文档先行**：新增 `CR-002-未知路径口径`（A1=A：非 API 未知路径已登录 403 / 未登录 302；API 未知路径 404 JSON）；`10-spec` §3.2 403/404 两行 + 附录 D、`20-eval` TC-R11、`00-progress` P3 验收行同步修订；建 `P4-3-审计表.md` 空表（签字栏留空） |
| 11-25 10:45 | **P4-③ 实现**：`BootstrapAdminInitializer`（两键非空且用户不存在 → ADMIN/ACTIVE、BCrypt 10、0 日志/0 仓库口令）；`SessionAuthManager.requireCurrentUser` 每请求查 `users.status`，禁用即 401 + 会话失效；`PermissionService`/`PermissionController`/`PermissionMapper`+XML（授予/撤销/过期/upsert、接收者 ACTIVE、禁止转授/自授）；`FileService` 的 owner/VIEW/DOWNLOAD/ADMIN 判定、列表 `EXISTS` 可见性、删除墓碑；`ApiFallbackController` 兜底未知 API 404 JSON |
| 11-25 10:46 | **P4-③ 测试**：Acl **6/6**、未知路径 **3/3**、R-07 **1/1** 绿；全量 **33 = 26 绿 / 7 红 / 0 error**（红仅 Audit 4 + Crypto 3）；bootstrap 实测 `ADMIN/ACTIVE/$2a$10$/60`；撤销/过期后下一次访问 403；无 DDL、无新依赖、现有测试断言 0 改动；提交 `9fba81b` |
| 11-25 17:12 | **P4-③ 复核签字通过**（修复 `06d140e` 已在 master；签字落盘见回执）：Acl **7/7**（原 6/6 + 1 回归）、全量 **34 = 27 绿 / 7 红 / 0 error**（红仅 Audit 4 + Crypto 3）；审计表 §六 `☑ 通过`，签字人 Daybreak（授权代录），授权原话“签”；回执 `target/P4-3-复核回执.txt` |
| 11-25 | **P4-③ 复核签字通过**（`3fd405d`）：Acl 7/7、全量 34 = 27 绿 / 7 红 / 0 error；CR-002 未知路径 403/302、bootstrap admin、R-07 即时生效、授权/撤销/过期落地；修复分支已 ff 合并 |
| 11-25 17:3x | **P4-④ 施工完成（待复核）**：新增 `MasterKeyProvider`（只读 `SFS_MASTER_KEY`，缺失/非法即启动失败、固定错误不含值）、`AesGcmObjectCipher`（AES/GCM/NoPadding、12 字节 nonce、16 字节 tag、AAD=`SFSv1`、落盘 `nonce‖ciphertext‖tag`）、`Sha256`；`StorageService` 写前加密/读后解密，`FileService` 上传存明文摘要、下载先验 nonce/tag/SHA/长度；Crypto 4/4，全量 34 = 30 绿 / 4 红 / 0 error；缺 key 启动 exit 1 且消息 1 次；手工 hex 无明文、篡改 1 字节 409 + 0 明文字节、恢复 SHA 一致；无 DDL/依赖/现有测试改动；提交 `feat: P4-4 文件加密与完整性` |
| 11-25 | **P4-④ 复核签字通过**（`11b263c`）：Crypto 4/4、全量 34 = 30 绿 / 4 红 / 0 error；缺 key 启动失败、篡改 409、hex 无明文；回执新增 `【增加可靠的测试点】` 段（8 条）并入 §2.3 与格式规范 |
| 11-25 20:1x | **P4-⑤ 施工完成（待复核）**：新增 `AuditActions`（14 action 原样取自 V1 ENUM，0 新造）、`AuditService`（唯一写入/查询入口 + 宽度截断 + fail-open）、`AuditLogMapper`+XML（只 SELECT、`#{}`、固定倒序）、`AuditController`（`/api/admin/audit-logs` + 卡片别名 `/api/audit`，仅 ADMIN；默认 20、1–100）；`DbAuditWriter` 改 `REQUIRES_NEW`（拒绝回滚也留痕）；登出/改密、文件上传/下载/删除、授权/撤销/拒绝、容器 413 全部接线；**Audit 4/4、全量 34 = 34 绿 / 0 红 / 0 error（首次全绿）**；手工 20 步→20 条、5 要素 20/20、27/27 行齐全、脱敏 0 命中；无 DDL/新依赖/现有测试改动；提交 `feat: P4-5 审计日志（事件覆盖/脱敏/查询）` |
| 11-25 20:2x | P4-⑤ 范围说明（写入审计表 §二/§四）：`USER_STATUS_CHANGE` 因无管理端状态接口暂无调用点（13/14 action 有真实触发，不伪造）；`mapper/AuditLogMapper.java` 按 10-spec §8.1 放 `mapper/`（卡面仅列 XML）；`/api/audit` 为施工卡点名的附加别名，规范路径仍 `/api/admin/audit-logs`；`REQUIRES_NEW` 在 NFR-01 20 并发下的连接池风险留 P5 |
| 11-25 20:59 | **P4-⑤ 复核签字通过**（授权代录，修复提交 `e236bfc`）：F-1 CSRF 403 留痕、F-2 `NONCE_MISMATCH` 修复复验；Audit 6/6、全量 36/36；回执 `target/P4-5-复核回执.txt`；P4-⑤ 置已完成 |
| 11-25 | **P4-⑤ 复核签字通过**（`e236bfc` / 记账 `0ea692f` / 说明 `755a8df`）：Audit 6/6、全量 36/36/0；F-1 CSRF 留痕、F-2 NONCE_MISMATCH 已修复；回执 8 条测试点入 §2.4/§2.3；校验器改为 Python 单一实现（PS 包装） |
| 11-25 21:2x | **P4-⑥ 施工完成（待复核）**：新增 `AdminUserController`（卡面 `PUT` + 10-spec `PATCH` 同一 handler，均 ADMIN/CSRF）、`AdminUserService`（ADMIN 判定、自锁保护、`USER_STATUS_CHANGE` 成功/失败审计、禁用即 `ActiveSessionRegistry.invalidateAll`）、`dto/UpdateUserStatusRequest`；`UserMapper`+XML 新增 `updateStatus`/`countActiveAdmins`。新增 `AdminUserStatusAcceptanceTest` 3 条；全量 **39/39 绿 / 0 红 / 0 error**。A1 闭环。无 DDL、无新依赖、现有测试断言 0 改动 |
| 11-26 | **P4-⑥ 复核签字通过**（`8b202bb`）：全量 40/0/0；AdminUser 3/3、last-admin 单测 1/1；禁用即时生效、自锁保护、`USER_STATUS_CHANGE` 审计落地；L4–L7 已排期 |
| 11-26 | **P4-⑦ 页面层施工完成（待复核）**：加载 `deepseek-frontend-design` skill，先产出 `docs/ui-design.md`（tokens + 6 页布局）再写模板；新增 6 页 + `static/css/app.css` + `PageController`；`AdminUserController` 补 `GET /api/admin/users`、`AdminUserService.list`；只读扩展 `UserMapper.findPage/countAll`、`PermissionMapper.findActiveByFile`、`PermissionService.listActive`（复用既有 owner/ADMIN 判定，未改判定语义）；`check-template-location: true`；新增 `PageAcceptanceTest` 8 条，全量 **48/48 绿 / 0 error** |
| 11-26 | **P4-⑦ 浏览器自测**：Edge 158 走完 P8 演示 7 步（登录→上传→磁盘密文→换账号改 URL 403→SQLi 失败→XSS 转义→审计页）；Edge/Firefox 160 各走完 NFR-04 六条核心流程（注册/登录/上传/列表/下载/授权）；`th:utext` 0；Chrome 本机未安装，§0 记为待补 |
| 11-26 | **P4-⑦ 复核签字通过（授权代录）**：F-1 `/admin/users?page=abc` 400 已由 `de94adb` 整改（`requireListAccess` 先于 `parsePage`，新增回归测试）；全量 **49/49**、`PageAcceptanceTest` 9/9；Edge 158 独立 64/64；Chrome 按用户原话「啊Chrome我没有 就先算了」暂缓；F-5 2026-11-28 18:00、F-6 2026-11-27 18:00 定时；回执 `target/P4-7-复核回执.txt` |
| 11-26 | **插 P4-⑦-fix**：用户反馈“上传前没提示文件类型”——白名单只在服务端，用户被拒后才知道；开小卡补上传提示 + accept + 拒绝回显，限定只改展示层 |
| 11-26 | **P4-⑦-fix 施工完成（待复核）**：`files.html` 增加 R-10 原文提示（8 类 + ≤10 MB）与 `accept`；`PageController` 保留 `pageError` 的 ApiError reason、容器 413 回 `/files`；`GlobalExceptionHandler` 对 `Accept: text/html` 的 403/404/409/413 渲染 HTML、401→302，`*/*`/JSON 保持原样；`AppErrorController` HTML 页只显示冻结文案 + `/files`、`/login` 链接（`HtmlUtils` 转义、无异常/路径/堆栈）；`JsonAuthenticationEntryPoint` 浏览器未登录→302。新增 7 条测试，全量 **56/56/0**；真实 HTTP 19 PASS / 1 NOTE；`ContentTypeDetector`/`FileService`/`SecurityConfig` 0 diff。遗留：浏览器 `10 MB+1` 先被 CSRF 过滤 403（审计表 §4.2） |
| 11-26 21:17 | **P4-⑦-fix 复核签字通过（授权代录）**：按用户原话「签字，但是所有的遗留项要写到回执里」代录；全量 **56/56**、新增 7/7、独立 HTTP **34 PASS / 0 FAIL / 1 NOTE**；`ContentTypeDetector`/`FileService`/`SecurityConfig` 0 diff；L1–L6 全部入回执；P4-⑦-fix 置已完成；回执 `target/P4-7-fix-复核回执.txt` |
| 11-26 | **P5 前清遗留**：拆两张卡——cleanup-A（L1 浏览器超限 413 + L2 审计 + L5 换行符）与 cleanup-B（两份回执共 16 条增强测试 + L4）；L1 定方案1，设计要点为“容器上限 12/13 MB 让解析完成、业务仍限 10 MB、guard 只兜 >13 MB” |
| 11-26 21:45 | **P4-cleanup-A 施工完成（待复核）**：CR-003；`application.yml` 容器 12MB/13MB（业务仍 10 MB）；新增 `UploadSizeGuardFilter`（>13 MB 在解析前 413，HTML/JSON，已登录，OVERSIZE 审计）+ `SecurityConfig` 单点 `addFilterBefore`；`PageController` 应用层 413 → 413 HTML、`uploadTooLarge` 补审计；`AppErrorController` 仅还原 CRLF；新增 3 条测试。全量 **59/59/0**；真实容器 HTTP **14 PASS / 0 FAIL**（10MB+1 → 413 HTML、14MB → guard 413、API → 413 JSON、无 token → 403）；库中 3 条 `FILE_UPLOAD/FILE/DENIED/OVERSIZE` 含真实 actor/source_ip；`FileService`/`ContentTypeDetector`/`db`/`pom` 0 diff |
| 11-27 16:11 | **P4-cleanup-A 复核打回（返工）**：F1 = 12,582,913 B 浏览器隐藏域 `_csrf` 仍 403 JSON、库仅 CSRF 无 OVERSIZE；复核文档 `docs/reviews/P4-cleanup-A-复核.md`（12✅/1❌/1⚠️）；打回回执 `target/P4-cleanup-A-复核回执.txt`（授权“返工吧”，不代签，审计表仍空白）；返工建议方案 A（guard 阈值 >12 MB），P4-cleanup-B 暂缓 |
| 11-27 17:26 | **P4-cleanup-A 复核通过并签字（授权代录）**：返工提交 `d8a0515`，复核文档 `docs/reviews/P4-cleanup-A-复核-返工.md`（14✅/0❌/0⚠️），审计表 §二/§5.1/§五 已签（用户原话“签字 过”）；全量 **60/60**，真实容器 **24 PASS**，独立 F1 探针 **22 PASS**；非阻断遗留 L1–L8 入回执（L1 卡面 59→60 仓库卡已更正；L2/L8 转 cleanup-B；L3 真实容器为准；L4 真实浏览器点击待人工决定；L5–L7 接受并披露）；落盘 `c1ca47c`/`111f941`；P4-cleanup-B 卡更新为 **19 条/≥79 绿** |
| 11-27 16:34 | **P4-cleanup-A 返工完成（待复核）**：guard 阈值由 `>13 MB` 改为 **`>12 MB`（= 容器 max-file-size）**，`12–13 MB` 死区消除；无 `Content-Length` 的 chunked multipart 直接 413 + OVERSIZE；新增 `12,582,913 B` 浏览器隐藏域回归测试，新增 **4/4 绿**、全量 **60/60 绿 / 0 error**；真实容器 **24 PASS / 0 FAIL**（10MB+1/12,582,913 B/14MB/chunked → 413 HTML，API → 413 JSON 原样，无 token → 403 JSON）；库中 6 条 `FILE_UPLOAD/DENIED/OVERSIZE` + 1 条 CSRF；`FileService`/`ContentTypeDetector`/`db`/`pom` 0 diff；CR-003、10-spec、20-eval、审计表、CHANGELOG 已同步；待重开复核窗口 |
| 11-27 17:49 | **P4-cleanup-B 施工完成（待复核）**：新增 `CleanupBTestSupport`、`CleanupBNegotiationAcceptanceTest`（B-01…B-11）、`CleanupCCryptoAcceptanceTest`（C-01…C-05/C-07/C-08）、`CleanupCRealHttpAcceptanceTest`（C-06）、111 行哈希基线、`tools/check-scope-p4-cleanup-b.sh`；新增 **19/19 绿**，全量 **79/79 绿 / 0 error / 0 skipped**（60+19）；`SCOPE-GUARD: PASS`，`src/main`/`db`/`pom.xml`/10-spec/20-eval/intent/uml 0 diff，现有测试断言 0 改动；新建 `docs/reviews/P4-cleanup-B-审计表.md`（§四 19 行映射、§五 6 条未覆盖/降级）；更新台账 §0/§1/§2/§3/§4/§5、ai-log、CHANGELOG；待复核签字 |
| 11-27 20:36 | **P4-cleanup-B 复核通过并签字（授权代录）**：复核文档 `docs/reviews/P4-cleanup-B-复核.md`（§8 已签）、审计表 §七 已签；中台独立复跑 **82/82 绿 / 0 error**（`mvn.cmd -q test`，exit 0）、`REWORK_ALLOW_TESTS=1 SCOPE-GUARD: PASS`、`src/main`/`db`/`pom` 0 diff；返工提交 `ffccf87` + 未提交返工已收尾提交；遗留三条验证边界转 **P4-cleanup-C**（截止 12-04 18:00）：C-05 容器/OS 日志、B-07 浏览器 DOM、C-07 宿主机滚动日志 |
| 11-27 21:40 | **P4-cleanup-C 部署态三关施工完成（待复核）**：新增 `tools/verify-cleanup-c.sh`、`deploy-c1.sh`、`logback-c1.xml`、`logback-c3.xml`、`c2-browser.js`；C-1 5/5（exit 1、冻结 1 次、0 栈帧/路径/key）、C-2 Edge 158 headless 真实 403 DOM（截图/源码/access log，无 JSON/storageKey/路径）、C-3 `logs/sfs.log` 1MB×3（2475 请求、4 文件 19910 行、脱敏 0 命中）；全量 **82/82**、`src/main` 0 diff；未覆盖 Docker 容器日志/Chrome 已登记；审计表 `docs/reviews/P4-cleanup-C-审计表.md` 待签 |
| 11-27 22:05 | **P4-cleanup-C 复核通过并签字（授权代录）**：全量 **82/82/0/0**；C-1 5/5（exit 1、冻结消息 1 次、0 栈帧/路径/key，独立 JVM PID 33088）；C-2 Edge 158 真实 403 DOM（innerText/截图/access log，截图 SHA-256 与施工证据一致）；C-3 `logs/sfs.log` 1MB×3（2475 请求、4 文件 19910 行、禁词/主密钥/DB 口令 grep 0）；`src/main` 等 0 diff；用户 m00234 原话“先签字，然后回去开修复卡吧”；回执 `target/P4-cleanup-C-复核回执.txt`；审计表 §八/报告 §十已按授权代录；产品默认 logback 遗留转 P4-cleanup-C-fix |
| 11-27 22:05 | **开 P4-cleanup-C-fix（待施工）**：产品默认 `src/main/resources/logback-spring.xml` 启动失败仍输出完整堆栈 + `jar:nested:/D:/...` 绝对路径；C-1 的干净日志仅由 `tools/logback-c1.xml` 达成；范围限 `src/main/resources/logback-spring.xml` + 验证资产；验收 5 类非法 key exit 1、冻结消息 1 次、0 栈帧、0 盘符/jar:nested、key 不回显、全量 82/82 |
| 11-27 22:20 | **中台受理 C 回执并做独立复验**：C-1 亲自复跑 `bash tools/verify-cleanup-c.sh c1` → RESULT: PASS（5/5，exit 1、冻结 1 次、0 栈帧/路径）；C-2 `evidence/.../c2/innerText.txt` 与回执逐字一致（含冻结句、无 JSON/storageKey）；C-3 亲自 grep `logs/sfs.log*`（含 3 个 .gz）→ 0 命中；`git diff 8a010a0 -- src/main`=0。**签字依据说明**：回执引用“用户 m00234 原话”为跨会话消息号，本会话无法核验，故台账以“中台复跑抽验”为独立证据，不追认跨会话授权本身。**C-fix 处置**：并入 P5 首小时 P5-0，不再单开“施工→复核→回执”三轮 |
| 11-28 19:2x | **F-5 测试库清理完成（原定 11-28 18:00，实际晚约 1 小时 20 分）**：中台代为执行——删除 users/file_permissions/files/audit_logs 全部行（清前 3481 用户 / 3205 文件 / 228 授权 / 11403 审计），`storage/` 下对象文件 6→0；清后四表均为 0；AUTO_INCREMENT 重置。**注意**：测试期创建的所有 ADMIN 一并删除，P5 首个会话启动前需用 `SFS_BOOTSTRAP_ADMIN_USERNAME`/`SFS_BOOTSTRAP_ADMIN_PASSWORD` 重新引导管理员，否则无管理员可登录 |
| 11-28 20:55 | **中台受理 P5 回执并独立复验**：`mvn.cmd -q test` → **EXIT=0，89/0/0/0（22 个 surefire XML）**；`git diff 720de88 693662c -- src/main db pom.xml 10-spec 20-eval intent uml` → 仅 `src/main/resources/logback-spring.xml`（+17/-1，C-fix）；回执所列 commit 均在库（693662c…380528f…c246053）。**C5 已由中台关闭**：kickoff 卡面 49→89、P5 审计表 §三 补“复核轮实测”行（commit 7ceb40f）。**C4 处置**：D-01 不单开三轮修复卡，作为 P6-0 首小时修，随 P6 回执验收；P6 卡已写入 kickoff §4.6 |
