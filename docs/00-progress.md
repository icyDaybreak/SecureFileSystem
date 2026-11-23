# 总进度台账

> **用途**：跨会话的唯一进度源。每个子会话开工先读这份；收工必须回来改这份。
> **原则**：聊天记录不算证据，只有写进文件或 commit 的才算。
> **维护**：总进度会话（本对话）负责汇总与发卡；每个子会话交回「交接块」（格式见 [00-kickoff.md](00-kickoff.md)）。
> **配套**：[02-整体工作流程.md](../02-整体工作流程.md)（做什么）｜[00-kickoff.md](00-kickoff.md)（每个会话怎么开）

---

## 0. 当前状态

| 项 | 值 |
|---|---|
| 当前阶段 | **P3 骨架与架构评审**（P2 已复核通过） |
| 当前步骤 | 开 P3 会话：主类 / `/health` / 配置 / 异常处理 + 4 个依赖 |
| 状态 | P2 已完成；P3 未开始（卡已就绪） |
| 阻塞 | 无（V1 已执行，4 张表已建；`SFS_MASTER_KEY` 仍待 P4-④） |
| 今日目标 | P3 空壳能启动，`/health` 返回 200，测试仍保持 26 红 |

---

## 1. 阶段进度

状态取值：`未开始` / `进行中` / `待验收` / `已完成` / `打回`

| 阶段 | 子会话标题 | 状态 | 产出物 | 验收标准 |
|---|---|---|---|---|
| P0 环境准备 | `P0 环境准备` | 已完成（总会话复核 ✅） | `.tools/` 工具链；`pom.xml`、`.gitignore`、`db/00-init.sql`；`sfs_app` 可连库；首次提交 `fb71844` | 4/4：`mvn -v` 正常；`mvn -q -DskipTests package` BUILD SUCCESS；`mysql -u sfs_app ... select 1` 返回 1；`git status` 干净 |
| P1 意图与需求 | `P1 意图与需求` | 已完成（总会话复核 ✅，修正 3 处） | `docs/00-intent.md`：意图（G1–G3）、34 条功能需求 R-01…R-34、8 条 NFR、威胁 S-01…S-13、追溯矩阵（34+13 行）；复核补 §7.5「404/403 口径」 | 34/34 需求有量化验收标准 + 验证方法；S-01…S-10 与 02 P5 同序；禁用词 0 命中 |
| P2 规格与评测集 | `P2 规格与评测集` | **已完成（总会话复核 ✅）** | `docs/10-spec.md`（4 表 DDL / 接口表 / AES-GCM / 审计脱敏 / R-01…R-34 附录 / NFR-01 并发参数）；`db/V1__create_core_tables.sql`；`docs/20-eval-cases.md`（47 条）；`.ai/skills/java-secure-file-system.md`（6 段 6 红线）；测试骨架 5 类 26 @Test（全红）；`docs/uml/03-class.puml` 已按 DDL 对齐 | 规格可让未参与者照做；`tools/mvn -q test` 编译成功、测试实跑、**26/26 失败**（不是编译错）；10-spec 附录 34 行、20-eval 47 条、skill 6 段/6 红线、数字与 intent 一致、`db/V1__` 与 DDL 逐字段一致、密钥字面量 0。复核：实跑 26/26 红 0 error；DDL 4 表 identical；TC 34+13；skill 6 段 6 红线 |
| P2.5 UML 设计图 | （无子会话，用户补做） | 已完成 | 6 张：用例 / 部署 / 类 / 包(架构) / 登录时序 / 下载时序，`docs/uml/` + `out/*.png` | 6 张渲染通过、中文无乱码、与 R 表一致 |
| P3 骨架与架构评审 | `P3 骨架` | 未开始 | 可启动工程、架构评审记录 | `mvn spring-boot:run` 成功，`/health` 返回 200 |
| P4-① 用户与认证 | `P4-1 认证` | 未开始 | 注册/登录/退出、BCrypt、会话、CSRF | 6 步循环走完 + 本模块用例通过 |
| P4-② 文件管理 | `P4-2 文件` | 未开始 | 上传/列表/下载/删除、元数据、存储层 | 同上 |
| P4-③ 访问控制 | `P4-3 权限` | 未开始 | RBAC + 资源级授权、共享授权 | 越权被拒（403，不泄露存在性） |
| P4-④ 文件安全 | `P4-4 加密` | 未开始 | AES-GCM 加解密、SHA-256 校验、密钥注入 | 磁盘密文不可读；篡改可检出 |
| P4-⑤ 审计日志 | `P4-5 审计` | 未开始 | 事件记录、脱敏、查询 | 日志含操作者/动作/资源/结果，不含口令与 Token |
| P5 安全渗透 | `P5 渗透` | 未开始 | S-01…S-10 攻击记录 + 性能数据 | 每条都有"做法 + 结果 + 证据" |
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

---

## 3. 待你签字（不签不许往下走）

| # | 事项 | 为什么必须人定 | 状态 |
|---|---|---|---|
| 1 | JDK 选 Temurin 21 LTS 还是沿用 Oracle 24 | 影响 `pom.xml`、报告 3.2、是否能用 Lombok | **已定：Temurin 21 LTS**（11-23） |
| 2 | 安装软件 / 改环境变量 / 启服务 | 动系统，不可轻易回滚 | **改为：用户跑脚本装到工程内 `.tools/`**（11-23） |
| 3 | 建库建账号（DDL）、生成 `SFS_MASTER_KEY` | 数据与密钥，须人工主导 | **DDL 已完成**（11-23，`select 1` 通过）；`SFS_MASTER_KEY` 待生成 |
| 4 | 认证/授权核心逻辑的实现方案 | 写错等于没做安全 | 未到 |
| 5 | 新增/升级依赖 | 供应链风险 | 未到 |
| 6 | 改测试以迁就实现 | 等于自己发合格证 | 未到 |
| 7 | 执行 `db/V1__create_core_tables.sql`（建 4 张业务表） | 结构变更，须人工执行或明确授权 | **已执行**（11-23 22:58，`SHOW TABLES` 见 4 表） |
| 8 | `forkCount=0` 写进 pom（沙箱不能 fork 子进程） | 影响交付工程在老师机器上的测试行为 | 已接受；**P7 前迁到 tools/mvn 或 profile** |

---

## 4. 下一步（最多 3 条，按顺序）

1. 开 P3 子会话（标题 `P3 骨架`），贴 [00-kickoff.md](00-kickoff.md) §4「下一张」的卡
2. P3 交回后复核：`/health` 200、jar 可执行、测试仍 26 红、依赖树无冲突
3. 复核通过后出 P4-① 认证卡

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
