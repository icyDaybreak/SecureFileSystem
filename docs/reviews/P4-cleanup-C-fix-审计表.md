# P4-cleanup-C-fix 产品默认 logback 启动失败脱敏（修复卡 / 审计表）

> **卡号**：P4-cleanup-C-fix
> **来源**：`docs/reviews/P4-cleanup-C-复核报告.md` §7.1；`docs/reviews/P4-cleanup-C-审计表.md` §六 第 3 条；用户 m00234 指示“先签字，然后回去开修复卡吧”。
> **日期**：2026-11-27
> **状态**：**施工完成，待复核**（2026-11-28 并入 P5-0；复核随 P5 回执一起，不单开三轮）
> **优先级**：P1。若 P5 的验收口径包含“产品默认启动失败也不得输出堆栈/绝对路径”，本卡是 P5 阻断项；若 P5 接受“部署层过滤 + 产品侧登记”，本卡仍应在 P5 前关闭。
> **范围**：产品默认 `src/main/resources/logback-spring.xml` + 验证资产（`tools/**`、`docs/**`、新增测试）。`src/main/java/**`、`db/**`、`pom.xml`、`docs/10-spec.md`、`docs/20-eval-cases.md`、`docs/00-intent.md`、`docs/uml/**` 与现有测试断言 **0 改动**。无 DDL、无新依赖、无新状态码。

---

## 一、背景与根因

P4-cleanup-C 的 C-1 证明：用部署层 `tools/logback-c1.xml` 启动时，5 类非法 `SFS_MASTER_KEY` 均 exit 1、冻结消息恰好 1 次、0 栈帧、0 盘符/`jar:nested` 路径、key 不回显。

但**产品默认** `src/main/resources/logback-spring.xml` 没有做同样的抑制：

- 默认 pattern 在 `src/main/resources/logback-spring.xml:14`，只有 `%msg%n`，没有 `%ex` 抑制；
- logback 对未捕获的 throwable 会自动追加完整堆栈；Spring Boot 启动失败链里还会出现 `jar:nested:/D:/...` 绝对路径；
- P4-cleanup-C 的 B 证据：默认启动失败日志 **129 行**，冻结消息在 **:121**，`jar:nested` 在 **:19-20**；
- `MasterKeyProvider` 的冻结消息本身不含 key（已由 C-1 证明），但堆栈/绝对路径泄漏了内部类名、部署盘符与 jar 布局。

**结论**：C-1 的“干净日志”是**部署层过滤**的结果，不是产品默认行为。本卡只修产品默认，不重新讨论 C-1 的结论。

## 二、目标与非目标

### 2.1 目标

1. 不传 `-Dlogging.config` 时（即产品默认 `logback-spring.xml`），5 类非法 `SFS_MASTER_KEY` 启动失败：
   - 进程 **exit 1**；
   - 冻结消息 **恰好 1 次**；
   - **0 个堆栈帧**（`^[[:space:]]+at `）；
   - **0 个盘符/绝对路径**（`[A-Za-z]:[\\/]`）与 **0 个 `jar:nested`**；
   - key 原文 **0 命中**（含 nonbase64/short31/long33 的原值）。
2. 正常启动/业务日志保持现有结构化字段（`event_code`、`actor`、`resource`、`result`、`reason`、`duration_ms`、`http_status`），不因脱敏把正常日志一起吞掉。
3. 现有 C-1 部署脚本仍通过；全量测试仍 `82/0/0/0`。

### 2.2 非目标

- 不改 `MasterKeyProvider` 的校验逻辑、异常类型、冻结文案与 exit code；
- 不改容器/OS 日志、Chrome、24h 浸泡、headed/多浏览器、Docker 卷挂载轮转（这些仍是 P4-cleanup-C 已登记的未覆盖项）；
- 不把 C-3 证据入库、不加 mvn preflight（可作为后续小卡）；
- 不引入新依赖、不改 `pom.xml`、不改数据库。

## 三、允许改动

| 类型 | 允许 | 说明 |
|---|---|---|
| 产品配置 | `src/main/resources/logback-spring.xml` | 唯一允许的产品源文件；端口 C-1 已验证的 `%ex{0}` + `%replace(...)` + `%nopex` 方案，保留正常 `LOG_PATTERN` |
| 验证脚本 | 新增 `tools/verify-cleanup-c-fix.sh` | 默认 logback 的 5 类 key 检查；不得复用 `-Dlogging.config=file:tools/logback-c1.xml` |
| 测试 | 新增 `src/test/java/**` 中本卡专用测试类 | 只新增，不改现有断言；建议用真实 JVM 启动，不用 mock |
| 文档/证据 | `docs/reviews/**`、`docs/00-progress.md`、`CHANGELOG.md` | 审计表、证据、台账 |

**禁止**：改 `src/main/java/**`、`db/**`、`pom.xml`、10-spec、20-eval、intent、uml；改现有测试断言；把 `tools/logback-c1.xml` 的逻辑直接复制成“只在 C-1 生效”的临时开关。

## 四、验收标准（逐条可执行）

| # | 验收项 | 通过条件 | 证据 |
|---:|---|---|---|
| 1 | 5 类非法 key 均失败 | `missing/blank/nonbase64/short31/long33` 每案 java exit 1 | 每案日志 + `summary.tsv` 的 `exit_code` |
| 2 | 冻结消息唯一 | 每案 `frozen_count=1`；给出 `frozen_line` | `summary.tsv` + 日志行号 |
| 3 | 无堆栈 | `grep -cE '^[[:space:]]+at '` = 0 | 每案日志 |
| 4 | 无绝对路径 | `grep -cE '(jar:nested|[A-Za-z]:[\\/])'` = 0 | 每案日志 |
| 5 | key 不回显 | `grep -cF "<原 key>"` = 0（missing/blank 为 N/A） | 每案日志 |
| 6 | 正常日志不退化 | 正常启动日志仍含 `event_code=` 等结构化字段；root 仍 INFO | 正常启动样例日志 |
| 7 | C-1 不回退 | `bash tools/verify-cleanup-c.sh c1` → `C1_EXIT=0` | 复跑输出 |
| 8 | 全量 | `82 tests / 0 failures / 0 errors / 0 skipped`，exit 0 | surefire 18 个报告 + 全量日志 |
| 9 | 范围 | `git diff <base> -- src/main/java db pom.xml docs/10-spec.md docs/20-eval-cases.md docs/00-intent.md docs/uml` 为空；产品源只改 `logback-spring.xml` | 命令输出 |
| 10 | 证据入库 | 5 案日志 + `summary.tsv` + 全量日志提交（`*.log` 需 `git add -f`） | `git ls-files` |

## 五、必跑命令

```bash
# 0) 环境（审计表 P4-cleanup-C §一 step 0）
set -a; . target/test-env.sh; set +a

# 1) 构建（默认配置，不传 -Dlogging.config）
MSYS_NO_PATHCONV=1 cmd.exe /c "tools\mvn.cmd -q -DskipTests package"

# 2) 本卡 5 类非法 key（默认 logback）
bash tools/verify-cleanup-c-fix.sh all

# 3) C-1 部署层不回退
bash tools/verify-cleanup-c.sh c1

# 4) 全量
MSYS_NO_PATHCONV=1 cmd.exe /c "tools\mvn.cmd -q test"

# 5) 范围（base = 施工开始时 HEAD；当前为 5eeaa34）
git diff 5eeaa34 -- src/main/java db pom.xml \
  docs/10-spec.md docs/20-eval-cases.md docs/00-intent.md docs/uml
```

## 六、证据与交接

- 证据目录：`docs/reviews/evidence/P4-cleanup-C-fix/default/{missing,blank,nonbase64,short31,long33}.log` + `summary.tsv`；
- 全量日志：`target/review-p4-cleanup-c-fix/full.log`（或等价路径，交接时写明）；
- 交接必须包含：commit、5 案 exit code/frozen 行号、`stack_frames`/`path_hits`/`key_hits`、全量 82/0/0/0、范围 diff 为空、C-1 不回退；
- 不得只贴“通过”；不得用 `-Dlogging.config=file:tools/logback-c1.xml` 冒充默认配置。

## 七、实施提示

1. 先从 `tools/logback-c1.xml` 提取已验证的抑制片段：`%ex{0}`、`%replace(%ex{0}){'defined in URL \[[^]]*\]', ''}`、`%nopex`；只移植到 `logback-spring.xml` 的 encoder pattern，保留 `LOG_PATTERN` 的正常字段。
2. 先在本地用默认配置跑 5 案，确认 `stack_frames=0`、`path_hits=0`；若 `%replace` 仍留下 `jar:nested`，先查是 pattern 还是 Spring Boot 启动器输出，**不要**为了让断言变绿而把整条日志静默。
3. 若配置层无法同时满足“正常结构化日志”和“启动失败脱敏”，停下来在审计表登记冲突，不要擅自改 `src/main/java`；需要扩大范围时先改卡。
4. 新增脚本建议从 `tools/verify-cleanup-c.sh` 的 `run_c1` 复制断言逻辑，但**删除** `-Dlogging.config`，并显式断言“未传该参数”。

## 八、风险与回滚

- **诊断信息减少**：抑制堆栈后，现场只能看到异常类 + 冻结消息；建议在审计表记录“如需深度诊断，用受控的临时配置，不进入默认镜像”。不得默认输出 key/路径。
- **正常日志退化**：如果 pattern 改错，可能丢失 `event_code` 等字段；验收第 6 条必须抽查正常启动日志。
- **回滚**：只回滚 `src/main/resources/logback-spring.xml` 与新增验证资产；无 DB/schema/数据迁移，回滚不影响存量数据。

## 九、未覆盖边界（与本卡无关，保留原文）

Docker/OS 日志、Chrome、24h 浸泡、headed/多视口/多浏览器、Docker 卷挂载轮转、C-3 证据入库、mvn env preflight —— 均不在本卡范围；按 P4-cleanup-C 复核报告 §七 的登记处理。

## 九·补 施工记录（2026-11-28，施工方自测；签字仍留复核方）

- 产品改动仅 `src/main/resources/logback-spring.xml`：LOG_PATTERN 末尾追加
  `%replace(%ex{0}){'defined in URL \[[^]]*\]', ''}%nopex`；新增
  `com.sfs.SfsApplication=WARN`、`AnnotationConfigServletWebServerApplicationContext=ERROR`；
  root INFO 与全部结构化字段保留。
- 新脚本 `tools/verify-cleanup-c-fix.sh`：**不传** `-Dlogging.config`，先断言 argv/env 无 `LOGGING_CONFIG`，
  再跑 5 类非法 key；随后正常启动一次检查 `/health` 与结构字段。
- 实测（`docs/reviews/evidence/P4-cleanup-C-fix/default/summary.tsv`）：

| case | exit | frozen | frames | path | key | logging_config |
| --- | --- | --- | --- | --- | --- | --- |
| missing / blank / nonbase64 / short31 / long33 | 1 ×5 | 1 ×5 | 0 ×5 | 0 ×5 | 0 / N/A | 0 |

- 正常启动：`/health`=200、结构化字段行 11、path 命中 0（`normal-check.txt`）。
- 回归：`bash tools/verify-cleanup-c.sh c1` → `C1_EXIT=0`（部署层未回退），复跑后用
  `git checkout -- docs/reviews/evidence/P4-cleanup-C/c1/` 还原被覆盖的 C-1 证据。
- 范围：`src/main/java`、`db`、`pom.xml`、10-spec、20-eval、intent、uml 0 改动；
  全量测试 89/89（含 P5 新增 7 条）。

## 十、签字（施工/复核完成后填写；当前为空）

| 项 | 结论 | 签字人 | 日期 | 备注 |
|---|---|---|---|---|
| 产品默认 logback 脱敏 | ☐ 通过 / ☐ 打回 | | | |
| 正常日志不退化 | ☐ 通过 / ☐ 打回 | | | |
| C-1 不回退 + 全量 82/82 | ☐ 通过 / ☐ 打回 | | | |
| 范围 0 越界 | ☐ 通过 / ☐ 打回 | | | |
| 总体 | ☐ 通过 / ☐ 打回 | | | |

> 本卡当前为**施工完成、待复核**；签字栏为空，AI 不自签。
