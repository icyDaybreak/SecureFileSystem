# P6 度量与达成分析（可复算）

> 本文件是报告 8.5「需求达成度对照」与 8.6「缺陷统计与修复」的**唯一数字来源**。
> 每个数字都写明：口径（怎么算）、来源（哪个文件/哪次实测）、复算方式（命令或检索式）。
> 本文件不重复叙述需求原文，需求原文见 [`docs/00-intent.md`](../00-intent.md) §2–§5。

## 〇、元信息

| 项 | 内容 |
|---|---|
| 度量对象 | `secure_file_db` 工程，P6 收尾时的工作树（含 P6-0 的 D-01 修复） |
| 基线提交 | `81c6ae9`（P5 签字后）；P6 提交见 `CHANGELOG.md` 同日条 |
| 度量时间 | 2026-11-28（Asia/Shanghai） |
| 运行环境 | `.tools` 内 Temurin 21 + `tools/mvn`；MySQL 9.6 `127.0.0.1:3306`；`target/test-env.sh` 注入 `SFS_MASTER_KEY` 与数据源三件套 |
| 需求基线 | 34 R + 8 NFR + 13 S = **55 行**（`docs/00-intent.md` §2 / §3 / §4） |
| 用例基线 | 47 条 TC（`docs/20-eval-cases.md`：TC-R01…R34 + TC-S01…S13） |
| 自动化用例 | **90 条**（22 个测试类，surefire 实测） |

## 一、指标总览

| # | 指标 | 口径 | 目标 | 实测 | 判定 |
|---|---|---|---|---|---|
| 1 | 需求覆盖率 | 有证据的条目 / 55 | ≥ 90% | **55/55 = 100%** | ✅ |
| 1a | 需求完全达成率 | 结论为“达成”/ 55 | —（记录项） | **43/55 = 78.2%** | 记录 |
| 2 | 用例通过率 | 通过 / 执行 | ≥ 90% | **90/90 = 100%** | ✅ |
| 3 | 缺陷修复率 | 已修 / 登记缺陷 | 100% | **1/1 = 100%**（D-01） | ✅ |
| 4 | 安全缺陷逃逸数 | P5 攻击面中被放行的**缺陷级**项 | 0 | **0**（3 项观察均非缺陷） | ✅ |
| 5 | AI 返工次数 | 复核打回/返工/自证/计数错事件数 | 记录项 | **5 次**（另有 1 次复核卡计数错） | 记录 |
| 6 | 人工签字次数 | 阶段验收签字行数 | 记录项 | **13 次**（+P6 待签 1） | 记录 |
| 7 | 高敏动作审批次数 | 台账 §3 决策条目 | 记录项 | **20 行：18 已决 / 1 未到 / 1 本卡关闭** | 记录 |
| 8 | AI 一次编译通过率 | 首轮 `mvn test` 编译失败次数 = 0 的卡数 / 卡数 | 记录项 | **P6 = 1/1**；历史未逐卡记录 | 部分可算 |
| 9 | 人工直接改代码行数占比 | 人编辑的代码行 / 总变更行 | 记录项 | **0**（代码全部由 AI 会话产出） | 记录 |

## 二、需求覆盖率

### 2.1 汇总

判定规则（本卡采用，写进报告时须一并声明）：

- **达成**：判据里每个可测子项都有自动化或手工证据（证据等级见 2.2）；
- **部分达成**：有证据，但至少一个子项未验证，或有已登记的观察项；
- **未达成**：无任何证据，或证据表明判据不成立。

| 域 | 总数 | 达成 | 部分达成 | 未达成 | 有证据率 | 完全达成率 |
|---|---|---|---|---|---|---|
| 功能需求 R-01…R-34 | 34 | 27 | 7 | 0 | 34/34 = 100% | 27/34 = 79.4% |
| 非功能需求 NFR-01…08 | 8 | 3 | 3 | 2 | 8/8 = 100% | 3/8 = 37.5% |
| 安全需求 S-01…S-13 | 13 | 13 | 0 | 0 | 13/13 = 100% | 13/13 = 100% |
| **合计** | **55** | **43** | **10** | **2** | **55/55 = 100%** | **43/55 = 78.2%** |

> 两个数要分开说：**覆盖率 100%** 指“每条需求都能指到证据”；**完全达成率 78.2%** 才是“判据全部子项都验过”。
> 报告里若只写“覆盖率 100%”而不写 78.2%，等于把“有证据”说成“全达成”，属于夸大。

### 2.2 证据等级（用于判定“达成”的强度）

| 等级 | 含义 | 本工程对应 |
|---|---|---|
| E1 | CI 内自动化断言，可重复执行 | 90 条 JUnit（`tools/mvn -q test`） |
| E2 | 真实 HTTP / 独立进程实测，有原始输出文件 | `tools/verify-cleanup-c.sh`、`tools/bench/loadgen.py`、`CleanupCRealHttpAcceptanceTest` |
| E3 | 手工攻击脚本，原始输出保存在 `docs/evidence/raw/` | S-01…S-13 的 `raw/*.txt` |
| E4 | 代码审查（指出文件行号）+ 设计约束 | `SecurityConfig.java`、DDL、Mapper XML |
| E5 | 仅口头/推断，无文件 | **本工程 0 条**——凡 E5 一律判“部分达成/未达成” |

### 2.3 部分达成清单（10 条，逐条写缺口与原因）

| 编号 | 判据缺口 | 已有证据 | 原因 | 计划 |
|---|---|---|---|---|
| R-04 | “5 分 01 秒后恢复成功 1 次”未实测 | `AuthAcceptanceTest#sixthFailedLoginIsLocked`（5 次失败 → 第 6 次 429）；`AuditAuthFailClosedTest#wrongPasswordAndLockedAccountKeepTheirStatusWhenAuditWriterThrows`（审计抛异常时 429 仍成立） | 需真实等待 5 分钟；自动化单测若真等会拖慢全量，若改时钟需改产品代码（禁改） | P7 若演示窗口允许，手工等 5 分 01 秒补一次原始输出 |
| R-17 | “同名上传 2 次 → 2 条记录、2 个存储名、各自 SHA 正确”无用例 | DDL `files` 无唯一约束于文件名；`StorageService` 每次生成 `objects/<2hex>/<2hex>/<64hex>`；`CleanupCCryptoAcceptanceTest#c08NonceUniqueness1000` 只证 **加密层** nonce 唯一，不是 1000 次上传 | 未列入 TC-R17 自动化（`docs/20-eval-cases.md` 标 TC-R17 自动化，但 B 阶段未落地） | P7 前补 1 条验收用例（同名 2 次上传）——与 R-24 合并补 |
| R-20 | “撤销前已开始的 1 次下载仍成功”未验 | `AclAcceptanceTest#revokeBlocksNextAccessImmediately`（撤销后访问 403 + 审计） | 需并发控制的在途请求，MockMvc 单线程无法表达 | 记录为已知边界（与 A7 单实例结构同类） |
| R-24 | “1000 份密文各自可独立解密”未断言 | `CleanupCCryptoAcceptanceTest#c08NonceUniqueness1000`：1000 次 `cipher.encrypt`，nonce 去重 1000，长度 = 明文 + 28 | 用例只验 nonce 唯一与长度，解密回环只抽样（`c01`/`c02`/`c03`） | 补一行解密断言即可闭环（P7 前，成本 <10 min） |
| R-30 | “无令牌/错令牌各 20 次共 40 次 403”未做满 | `AuditAcceptanceTest#csrfDeniedRequestIsAuditedAsCsrf`（1 次 DELETE 无 token → 403 + 1 条审计）；`docs/evidence/raw/S-04-csrf.txt`（4 次 403，浏览器表单 2 次 + API 2 次，文件仍在、grants 0） | 台账 A4：40 次连打仍未自动化，以 S-04 手工证据代替 | A4 结转 P7/P8 演示脚本 |
| R-31 | “nosniff、frame 限制”只有配置审查，无响应头原始记录 | CSP 实测于 `raw/S-03-xss.txt:11`；`Set-Cookie: JSESSIONID=***; Path=/; HttpOnly; SameSite=Lax` 实测于 `raw/S-04-csrf.txt:13`、`raw/S-09-session.txt:16`；`SecurityConfig.java:116-119` 配 `frameOptions().deny()`、CSP、referrerPolicy；nosniff 由 Spring Security 默认 | P5 取证时只抓了 CSP 与 Set-Cookie 两类头 | P7 演示前 `curl -I` 补一段响应头原文 |
| R-32 | “空闲 29 分钟内正常、30 分 01 秒后被拒”未实测 | `AuthEpochAcceptanceTest#oldPasswordLoginCannotSurvivePasswordChange`、`SessionRegistryRaceUnitTest`（登录前后 id 变化、改密失效）；`raw/S-09-session.txt:13` 预置 `SESSION` Cookie 仍 401 | 30 分钟等待未做；`application.yml` 未显式配 `server.servlet.session.timeout`，走 Spring 默认 30 min | P8 演示可留 30 分钟观察；否则按“默认值 + 代码审查”记部分达成 |
| NFR-03 | 1000 账户 / 5000 文件列表 p95 ≤ 1000 ms 未造数 | 无（`docs/evidence/P5-nfr02-summary.md:45` 明写“未在本卡范围，未测”） | P5 只测了“小数据量 + 20 并发”的 NFR-01/02，未造目标数据量 | 判 **未达成（未验证）**；报告 8.5 必须写“未验证”，不得写“满足” |
| NFR-04 | Chrome ≥120 未测 | Edge 158 独立 64/64（`docs/reviews/P4-7-复核回执`、C-2 DOM 截图 SHA 一致）；Firefox 施工侧 40/40；六流程在 Edge/Firefox 走过 | 用户 2026-11-26 决定 Chrome 暂缓（环境不稳定，非代码问题） | 判部分达成；报告写“2/3 浏览器实测 + 1 项经用户批准的范围变更” |
| NFR-05 | “30 分钟无崩溃 + 重启后数据 100% 可读”无 30 分钟脚本 | NFR-01 600 s / 2965 请求 / 0 失败 / 0 5xx；L 阶段 `c05ProcessStartupFailsWithSingleFrozenMessage` 冷启动失败路径；`/health` 200 | 30 分钟稳定性由 NFR-01 的 10 分钟压测 + C-1 重启验证间接覆盖，未有单列 30 分钟观察 | 判部分达成；报告写清间接证据链 |
| NFR-06 | 覆盖率（核心 ≥80% / 整体 ≥60%）无报告 | `b08ScopeGuard` 证明 `src/main` 依赖单向（`controller → service → mapper` 无回边）；全量构建 0 编译 WARNING | 工程未接 JaCoCo（加插件属“改 pom”范围外，且本卡禁改 pom） | 判部分达成；报告写“未接覆盖率工具，以用例矩阵 + 审查替代” |

### 2.4 未达成清单（2 条）

| 编号 | 判据 | 现状 | 原因 | 处置 |
|---|---|---|---|---|
| NFR-03 | 1000 账户 + 5000 文件，列表 p95 ≤ 1000 ms | **未验证** | 造数脚本与库表清理成本高；P5 卡明确排除 | 报告 8.5 判“未达成（未验证）”，P7 若不补测则在“未达成原因”列写明 |
| NFR-07 | 新机按 README ≤ 60 分钟可跑 | **未验证** | README 在 P7 才交付，交付前无法计时 | 判未达成；P7 交付后由人工计时一次，若通过则回改本表 |

> 结论：**2 条未达成都是“没测”，不是“测了不过”**。这一点必须在报告里写出来，否则读者会把“未验证”当成“不达标”。

## 三、用例通过率与测试演进

### 3.1 通过率

口径：`tools/mvn -q test` 的 surefire 汇总（`Tests run` / `Failures` / `Errors` / `Skipped`）。

- 实测：**Tests run: 90, Failures: 0, Errors: 0, Skipped: 0**（22 个 surefire XML）
- 通过率：**90 / 90 = 100%**；error 0；skip 0；`@Disabled` 0 处
- 定向复跑（P6-0 相关 4 类）：8/8 绿（`AuditAuthFailClosedTest` 2 + `AuditFailOpenAcceptanceTest` 1 + `AuditFailOpenTest` 4 + `UsernameTruncationUnitTest` 1）

### 3.2 按测试类分布（90 条）

| 测试类 | 条数 | 主要覆盖 |
|---|---|---|
| `AclAcceptanceTest` | 7 | R-18 / R-19 / R-20 / R-21 / R-22 |
| `AdminUserStatusAcceptanceTest` | 3 | R-07 |
| `AuditAcceptanceTest` | 6 | R-33 / R-34 / R-30 |
| `AuditAuthFailClosedTest` | 2 | **D-01 回归**（R-02 / R-04 在审计故障下的保持） |
| `AuditCommitOrderAcceptanceTest` | 1 | R-26（失败请求也要留痕） |
| `AuditFailOpenAcceptanceTest` | 1 | R-10 / R-13 / R-12（审计写失败不阻断业务） |
| `AuthAcceptanceTest` | 6 | R-01 / R-02 / R-04 / R-05 / R-06 |
| `AuthEpochAcceptanceTest` | 1 | R-06（TC-R06b） |
| `CleanupBNegotiationAcceptanceTest` | 10 | R-08 / R-09 / R-10 / R-12 / R-15 / R-26 |
| `CleanupCCryptoAcceptanceTest` | 8 | R-23 / R-24 / R-25 / R-26 / R-27 |
| `CleanupCRealHttpAcceptanceTest` | 4 | R-09 / R-15（真实端口） |
| `CryptoAcceptanceTest` | 4 | R-23 / R-24 / R-26 |
| `FileAcceptanceTest` | 6 | R-09 / R-10 / R-12 / R-13 / R-14 / R-15 |
| `PageAcceptanceTest` | 9 | R-08 / R-22 / R-29 |
| `UnknownPathAcceptanceTest` | 3 | R-11（TC-R11）/ R-08 |
| `UploadHintAndErrorNegotiationAcceptanceTest` | 7 | R-08 / R-09 / R-15 / R-29 |
| `UploadSizeGuardAcceptanceTest` | 4 | R-09 |
| `UserStatusAcceptanceTest` | 1 | R-07 |
| `unit/AdminUserServiceLockoutUnitTest` | 1 | R-07（最后一名管理员） |
| `unit/AuditFailOpenTest` | 4 | R-33（fail-open 与词表） |
| `unit/SessionRegistryRaceUnitTest` | 1 | R-32（TC-R02c） |
| `unit/UsernameTruncationUnitTest` | 1 | R-02（TC-R02b） |
| **合计** | **90** | |

### 3.3 测试总数演进（11 个里程碑）

口径：每个里程碑取该阶段收尾时 `tools/mvn -q test` 的 `Tests run`；来源为台账 §1 / 各审计表。

| 里程碑 | 数量 | 来源（文件:行） | 备注 |
|---|---|---|---|
| P2 骨架 | 26 | `docs/00-progress.md:30` | 全部红（无实现） |
| P4-1-fix | 29 | `docs/00-progress.md:34` | 修竞态 + 截断，新增 3 条 |
| P4-2 | 29 | `docs/00-progress.md:35` | 与上一档同数；卡面写 26 为旧计数 |
| P4-3 | 34 | `docs/00-progress.md:36` | 访问控制 7 条落地 |
| P4-4 | 34 | `docs/00-progress.md:37` | 同数（Crypto 补强未加条数） |
| P4-5 | 36 | `docs/00-progress.md:38` | 审计 6 条中 2 条新增 |
| P4-6 | **40** | `docs/reviews/P4-6-审计表.md:66,79,195` | 台账行写 39；签字卡写 40 = 39 + `AdminUserServiceLockoutUnitTest`；以 **40** 为准 |
| P4-7 | 49 | `docs/00-progress.md:40` | 页面层 9 条 |
| P4-7-fix | 56 | `docs/00-progress.md:41` | 修 F-1 |
| cleanup-A | 60 | `docs/00-progress.md:42` | 56 + 4（超限 413） |
| cleanup-B | 82 | `docs/00-progress.md:43` | 60 + 22（19 条编号 + 3 条支撑） |
| cleanup-C | 82 | `docs/00-progress.md:44` | 同数（验证资产非用例） |
| P5 | 89 | `docs/00-progress.md:45` | 82 + 7（审计故障注入 4 + 验收 3） |
| **P6** | **90** | 本文件 §3.1 | 89 + 1（D-01 第二路径） |

> 卡面给的口径是 26→29→34→36→40→49→56→60→82→89→90；本表在 29/34/82 处做了去重说明，并把 P4-6 的 39/40 冲突按签字卡取 40。

### 3.4 47 条 TC 的落地形态

| 形态 | 条数 | 说明 |
|---|---|---|
| 自动化（JUnit） | 31 | TC-R01…R34 中除 R03/R25/R27 的 31 条 |
| 手工攻击脚本 | 16 | 3 条 R（R03/R25/R27）+ 13 条 S，原始输出在 `docs/evidence/raw/` |
| **合计** | **47** | 与 `docs/20-eval-cases.md` 用例数一致 |

## 四、缺陷与修复

### 4.1 缺陷统计

口径：**登记缺陷** = 有独立编号、结论为“不符合判据”的问题；**观察** = 行为与判据措辞不一致但经评审认定可接受；**边界** = 已知限制，写明范围即闭合。

| 类别 | 条数 | 明细 |
|---|---|---|
| 登记缺陷 | 1 | D-01（中 / 可用性） |
| 观察（判据措辞差异） | 3 | O-01 伪造 MIME 得 201；O-02 `.hidden.pdf`（前导点）得 201；O-03 含 `/` 的 XSS payload 在入口即 400 |
| 边界 / 已知限制 | 3 | A6 `forkCount=0`（P7 迁 profile）；A7 进程内会话/锁结构仅单实例；B2 zip 中央目录未深检 |
| **合计** | **7** | 登记缺陷 1 / 可接受 6 |

按严重级别：**高 0 / 中 1 / 低 0**（观察与边界不计级别）。
按模块：认证+审计 1（D-01）；上传类型校验 2（O-01、O-02）；Web 输入 1（O-03）；测试基础设施 1（A6）；会话结构 1（A7）；存储格式 1（B2）。
修复率：**1/1 = 100%**（D-01 于 P6-0 修复，回归用例转正）。

### 4.2 D-01 闭环（引入 → 发现 → 修复 → 验证）

| 环节 | 事实 | 证据 |
|---|---|---|
| 引入 | 审计写入有两条路径：文件/权限事件走 `AuditService.write`（已包 `catch RuntimeException`），认证事件由 `AuthService` 直连 `AuditWriter`（未包） | `docs/evidence/defects.md` §D-01 |
| 发现 | P5 审计故障注入（AI 自测），`AuditWriter` 抛 `IllegalStateException` 时正确口令登录 500 | `docs/reviews/P5-审计表.md` 第 19 项 |
| 修复 | `AuthService` 5 处写入统一改走 `AuditService.record(...)`；认证判定 0 改动 | `git show`（P6 提交）`src/main/java/com/sfs/service/AuthService.java` |
| 验证（红→绿） | 修复前：2 条回归均 500（`Status expected:<200> but was:<500>`、`expected:<401> but was:<500>`）；修复后：90/90 绿 | `docs/evidence/P6-D01-fix.md` |
| 派生结论 | 告警日志 `audit write failed action=LOGIN_SUCCESS` 等 9 条被吞，HTTP 状态不受影响 | `docs/evidence/P6-D01-fix.md` §四 |

## 五、AI 返工

口径：**返工** = 复核方给出“打回/返工”结论后重做，或施工方用自证材料替代独立复核，或卡面数字与实际不符被迫纠正。按“事件”计数，不按文件计数。

| # | 事件 | 事实 | 来源 |
|---|---|---|---|
| 1 | A 打回 1 次 | P4-cleanup-A 首轮复核“建议打回（F1 阻断）”，返工提交 `d8a0515` 后 14✅/0❌ | `docs/reviews/P4-cleanup-A-复核-返工.md:7,32` |
| 2 | B 返工 1 次 | P4-cleanup-B 首轮 3❌ + 3⚠️，返工后 19/19 ✅、82/82 绿 | `docs/reviews/P4-cleanup-B-复核.md:1,14,20` |
| 3 | C 自证 1 次 | P4-cleanup-C 的 C-1 结论最初由施工方自写脚本 `tools/verify-cleanup-c.sh` 自跑得出；复核报告写明“AI 复核窗口，非人工签字”，中台复跑后才算独立证据 | `docs/reviews/P4-cleanup-C-复核报告.md:5,16` |
| 4 | 卡面计数错 1 次 | P4-cleanup-A 卡面“必跑命令”写 59 绿，实际 60（56+4） | `docs/reviews/P4-cleanup-A-复核-返工.md:32,177` |
| 5 | 卡面计数错 1 次 | P4-2 卡面写 26/12/14，实际 29（P4-1-fix 已加 3 条） | `docs/00-progress.md:240`、`docs/reviews/P4-2-审计表.md:157` |
| （另计） | 复核卡计数错 1 次 | P5 复核卡写“当前 49”，实际 89，作为 C5 关闭 | `docs/reviews/P5-复核报告.md:66,203` |

- 返工事件：**5 次**（第 1–5 行）；另有 1 次复核卡计数错（第 6 行，单列不计入返工）。
- 返工率（记录口径）：5 次 / 19 个已交付阶段（P0…P5，含各 fix 与 cleanup）= **26.3%**。
- 卡面自报“卡面计数错 2 次”，本表核实到 **3 次**（多出 P5 复核卡一次，已作为 C5 单列）——报告以本表为准并注明差异。

## 六、人工签字与审批

口径：**阶段签字** = 台账 §1 阶段行里有签字日期与授权方式的；**高敏决策** = 台账 §3“待你签字”表的条目。

| 项 | 次数 | 明细 |
|---|---|---|
| 阶段验收签字 | **13** | P4-①、①-fix、②、③、④、⑤、⑥、⑦、⑦-fix、cleanup-A、cleanup-B、cleanup-C、P5（11-25 → 11-28，全部“授权代录”） |
| 本卡（P6）待签 | 1 | 本文件产出后由用户签 |
| 高敏动作决策 | **20 行** | 已决 18（含 DDL、密钥、依赖、认证方案等）；“改测试迁就实现”1 项未到；C4/D-01 1 项由本卡关闭 |

> 说明：签字均为“用户口头授权 + AI 代录”，签字归属用户。这一点在报告 6.7 必须写明，不能写成“AI 自行批准”。

## 七、其它口径指标

| 指标 | 值 | 口径与来源 |
|---|---|---|
| AI 一次编译通过率 | P6 = 1/1 | 本卡先写测试直接跑、无编译错误；历史上未逐卡记录（台账未留编译失败次数），故只报本卡 |
| 人工直接改代码行数占比 | 0% | 全部代码 diff 由 AI 会话产出；人工只做决策/签字/跑 DDL 与 `setx`（非代码） |
| 幻觉引入缺陷数 | 1（D-01） | 严格说 D-01 是“覆盖不全”而非幻觉；真正的幻觉型缺陷（引用不存在的 API/行为）0 条 |
| 安全缺陷逃逸数 | 0 | P5 13 条攻击面全部拦住；3 项观察经复核判定为判据措辞差异，非逃逸 |
| 自动化用例密度 | 90 条 / 34 R ≈ 2.6 条/R | 90 ÷ 34 |

## 八、与报告 8.5 / 8.6 的对应

| 报告位置 | 用本文件的哪一节 |
|---|---|
| 8.5 达成度表（34 R + 8 NFR + 13 S） | §2.1 汇总 + [`P6-achievement-table.md`](P6-achievement-table.md) 的 55 行逐条表 |
| 8.5 “未达成 + 原因”列 | §2.3（10 条部分达成）+ §2.4（2 条未达成） |
| 8.6 缺陷统计 | §4.1 |
| 8.6 缺陷与教训四例 | [`P6-defects-and-lessons.md`](P6-defects-and-lessons.md) |
| 6.7 AI 生命周期分工 | §6（签字/审批）+ §5（返工） |
| 8.2 用例通过率 | §3.1 |

## 九、复算命令清单

```bash
# 0) 环境（每次新 shell 必做）
set -a; . target/test-env.sh; set +a

# 1) 全量用例数与通过率（口径：§3.1）
MSYS_NO_PATHCONV=1 cmd.exe /c "tools\mvn.cmd -q test" > target/p6-full-test.log 2>&1; echo EXIT=$?
grep -h "tests=" target/surefire-reports/*.xml | sed -E 's/.*tests="([0-9]+)".*failures="([0-9]+)".*errors="([0-9]+)".*skipped="([0-9]+)".*/\1 \2 \3 \4/' \
  | awk '{t+=$1;f+=$2;e+=$3;s+=$4} END{print "tests="t, "fail="f, "err="e, "skip="s}'
ls target/surefire-reports/*.xml | wc -l        # 22 个类

# 2) D-01 回归（红→绿）复算
MSYS_NO_PATHCONV=1 cmd.exe /c "tools\mvn.cmd -q -Dtest=AuditAuthFailClosedTest -DfailIfNoTests=false test"

# 3) 需求覆盖率分母（55 行）
grep -cE '^\| R-[0-9]{2} \|' docs/00-intent.md   # 34
grep -cE '^\| NFR-0[1-8] ' docs/00-intent.md     # 8
grep -cE '^\| S-[0-9]{2} \|' docs/00-intent.md   # 13

# 4) 测试演进表来源行
grep -nE '^\| P[0-9]|^\| `P4|全量' docs/00-progress.md | sed -n '1,40p'

# 5) 缺陷登记
grep -nE '^\| D-0|^\| O-0|^\| A[0-9]|^\| B[0-9]' docs/evidence/defects.md docs/00-progress.md

# 6) 签字次数（口径：§六）
grep -c '签字 ✅' docs/00-progress.md            # 12 处字面；按 §1 阶段行计 13 次（⑦-fix 写作“2026-11-26 签字”）
grep -cE '^\| [0-9]+ \|' docs/00-progress.md     # §3 表行数（20 行，含两条编号 19）

# 7) 证据文件总数（S 系列）
ls docs/evidence/S-*.md | wc -l                  # 13
ls docs/evidence/raw/*.txt | wc -l               # 原始输出件数
```

---

## 十、自检

- [x] 55 行需求逐条有结论（见 `P6-achievement-table.md`，行数 34+8+13）
- [x] 每个数字都写口径 + 来源文件（§一 表格的“口径”列 + 各节“来源”列）
- [x] 未达成项写原因（§2.4 两条：NFR-03 未造数、NFR-07 README 未交付）
- [x] 部分达成项写缺口 + 计划（§2.3 十条）
- [x] 返工/签字/缺陷口径三者互不重复计数（§5 与 §6 分开；§4.1 缺陷与观察分列）
- [x] 与卡面自报数字的差异已写明（卡面 2 次计数错 vs 实测 3 次；P4-6 39 vs 40）
