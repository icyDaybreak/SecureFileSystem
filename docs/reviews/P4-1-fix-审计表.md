# P4-1-fix 认证竞态与用户名截断审计表（人工签字）

> **审计对象**：`fix: P4-1 认证竞态与用户名截断`（施工提交，哈希见 `git log --oneline -1`，复核包里也会给）
> **依据**：[P4-1-并发安全复核.md](P4-1-并发安全复核.md) 的 R-1 / R-2 / R-3 与 §5 方案 B、§7 测试、§10 截断；[00-kickoff.md](../00-kickoff.md) §3.3
> **为什么必须你签**：认证判定属审批清单 #1（“认证/授权核心逻辑，AI 禁止自行决定”）。AI 只做施工、自测与技术预审，**不构成审批**。
> **审计耗时**：约 10 分钟；看 4 个关键片段 + 跑 3 条命令。
> **日期**：2026-11-24

---

## 一、审计路线（按这个顺序，10 分钟）

### 第 1 步：看关键判定（约 4 分钟）

工程根目录开 PowerShell，逐段粘贴（用 `Select-String` 按关键字定位，不依赖行号）：

```powershell
# 1) R-1/R-3：登录先读 epoch、查库不截断、>32 直接 401、改密 update 后 bump
Select-String -Path .\src\main\java\com\sfs\service\AuthService.java `
  -Pattern 'currentEpoch|MAX_USERNAME_LENGTH|findByUsername\(username\)|bumpEpoch' -Context 2,3

# 2) R-1：signIn 在同一把用户锁内比对 epoch；不一致抛 401（不建会话）
Select-String -Path .\src\main\java\com\sfs\security\SessionAuthManager.java `
  -Pattern 'runWithUserLock|currentEpoch|authenticationFailed' -Context 2,3

# 3) R-2 + 附加项 a：register/invalidateAll 同一把锁；先失效后移除
Select-String -Path .\src\main\java\com\sfs\security\ActiveSessionRegistry.java `
  -Pattern 'lockFor|finally|remove\(userId' -Context 2,3

# 4) epoch 存储：按 normalized username + 256 条带锁；只有改密才建条目
Get-Content .\src\main\java\com\sfs\security\SessionEpochRegistry.java
```

> 也可以直接 `code .\src\main\java\com\sfs\service\AuthService.java` 打开看。

### 第 2 步：人必须亲自跑的 3 条命令

**命令 1：全量测试（期望 29 = 9 绿 / 20 红 / 0 error）**

```powershell
$env:SPRING_DATASOURCE_URL = 'jdbc:mysql://127.0.0.1:3306/secure_file_db?useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true'
$env:SPRING_DATASOURCE_USERNAME = 'sfs_app'
$env:SPRING_DATASOURCE_PASSWORD = Read-Host 'sfs_app password'
.\tools\mvn.cmd -q test

# 退出码是 1，属预期：20 条未实现模块的用例本来就红。核对下面这行汇总：
Get-ChildItem .\target\surefire-reports\*.txt |
  ForEach-Object { (Select-String -Path $_ -Pattern '^Tests run:').Line }
```

判定：`Tests run: 29, Failures: 20, Errors: 0, Skipped: 0`；其中 `AuthAcceptanceTest` 6/6 绿、`AuthEpochAcceptanceTest` 1/1 绿、`UsernameTruncationUnitTest` 1/1 绿、`SessionRegistryRaceUnitTest` 1/1 绿，其余 20 条与修复前完全一致。

**命令 2：并发竞争（期望 `RESULT: PASS`，旧口令会话全部 401）**

窗口 A 起服务（会问数据库口令；Ctrl+C 停止）：

```powershell
.\tools\run-dev.cmd -Port 18080
```

窗口 B 跑脚本：

```powershell
python .\target\manual-race-check.py http://127.0.0.1:18080 200
```

判定：末行 `RESULT: PASS`；`established after change returned: 0`；`/me checks: N checked, 0 not 401`。本次施工实测：200 次尝试、152 个旧口令会话、152×401、0 个改密后新建会话，`max_start=0.130s`、`max_latency=0.047s`。

**命令 3：33 字符用户名别名（期望 exact=200 / alias=401 / `RESULT: PASS`）**

窗口 B 继续（服务不用重启）：

```powershell
python .\target\manual-username-check.py http://127.0.0.1:18080
```

判定：`register(32) -> 201`、`login exact 32 chars -> 200`、`login 33+ chars alias -> 401`、末行 `RESULT: PASS`。这同时证明“32 字符账号本身能登录”，不是把账号整体打死。

> 两个 Python 脚本由本次施工生成在 `target/`（按卡要求 gitignore，不入库）；若 `target/` 被清理，需要施工会话重新生成。脚本只用标准库，不新增依赖。

### 第 3 步：逐项判，签字

---

## 二、逐项判定表

| # | 必须成立的断言 | 看哪里 | AI 预审结论 | 你判（通过/打回） |
|---|---|---|---|---|
| 1 | 旧口令通过验证的登录，不能在“改密 → 批量失效”之后登记会话；`signIn` 不一致时**不建会话、不写 SecurityContext**，直接 401 | `AuthService.authenticate`（先读 epoch）+ `changePassword`（update 后 bump）+ `SessionAuthManager.signIn`（锁内比对） | ✅ TC-R06b 先红后绿 | ✅ 通过 |
| 2 | `register` 与 `invalidateAll` 用同一把用户锁，并发下不产生孤立 Map / 逃逸会话 | `ActiveSessionRegistry.register/invalidateAll` + `SessionEpochRegistry.lockFor` | ✅ TC-R02c 先红后绿 | ✅ 通过 |
| 3 | 登录查库用**未截断**的 normalized 用户名；`truncate` 只用于 throttle key；>32 字符按统一 401 处理（不新增状态码） | `AuthService.authenticate` 的 `findByUsername(username)` 与 `MAX_USERNAME_LENGTH` 分支 | ✅ TC-R02b 先红后绿 + 手工 33 字符 PASS | ✅ 通过 |
| 4 | 现有 26 条测试结果不变：全量 29 = 9 绿 / 20 红 / 0 error；Auth 6/6 仍绿 | 命令 1 的 surefire 汇总 | ✅ 复核实测 29 = 9 绿 / 20 红 / 0 error | ✅ 通过 |
| 5 | 无 DDL、无新依赖、无新状态码；未改 10-spec / 20-eval / intent / db / uml / pom / 现有测试断言 | `git show --stat`、`git status`、`pom.xml`/`db/` 无 diff | ✅ 仅允许清单内 4 改 2 新增 + 3 测试 | ✅ 通过 |
| 6 | `invalidateAll` 改为**先失效后移除**（复核 §8 附加项 a） | `ActiveSessionRegistry.invalidateAll` 的 `try/finally` | ✅ | ✅ 通过（附 §4.5-2 观察） |
| 7 | 手工并发：改密同时用旧口令登录 200 次；改密返回后 1 秒内旧会话 `GET /api/auth/me` 全部 401 | 命令 2 输出 | ✅ 复核 150/150 401，0 个改密后会话（施工 152/152） | ✅ 通过 |
| 8 | 单实例假设已写明；多实例升级路径（epoch 搬 DB 列）未在本卡做 | `SessionEpochRegistry` 类注释、CHANGELOG | ✅ 文档已写 | ✅ 通过 |

> 说明：上表「你判」列为签字人 2026-11-25 的判定；复核窗口的逐项结论、原始输出与静态核对见 §四。

---

## 三、本卡主动声明的取舍（不构成打回理由，但报告里要写）

| # | 取舍 | 影响 | 建议 |
|---|---|---|---|
| 1 | epoch 存在 JVM 内存，**只保证单实例** | 多实例部署时各实例 epoch 不共享，旧口令会话可能在另一实例逃过改密失效 | 报告显式写“单实例假设”；多实例需加 `users.auth_version` 列走 CR（方案 C） |
| 2 | 改密 “UPDATE 哈希 → bump epoch” 之间有微秒级窗口 | 新口令登录若恰好落在窗口内，捕获旧 epoch，会被 fail-closed 拒 1 次 | 接受（复核 §5 方案 B 已说明）；重试即可 |
| 3 | epoch 条目只在改密时创建，不做淘汰 | 内存随“改过密的用户数”增长，不随登录尝试增长 | 当前规模可接受；用户删除/多实例时再处理 |
| 4 | >32 字符登录不查库、不跑 BCrypt、不参与 throttle | 这类尝试恒 401，开销极低；但与真实账号的 429 节奏不同 | 接受：卡片要求“直接 401”，且避免多一种可观察差异 |
| 5 | 手工脚本在 `target/`，不入库 | 清理 `target/` 后脚本丢失 | 复核窗口/报告引用本次证据；需要重跑时找施工会话 |
| 6 | 测试仍向本地库写随机用户与审计行 | 与 P4-① 遗留 E 相同 | P5 前建独立测试库或清理脚本 |

---

## 四、复核实测记录（2026-11-25，复核窗口）

> 审计对象：commit `44a79a5`（与 `git log --oneline -1` 一致）。以下命令由复核窗口在本机实跑；数据库口令仅以环境变量注入，未落盘。原始输出：`target/review-fix-test.log`、`target/review-fix-race-result.txt`、`target/review-fix-username-result.txt`（均 gitignore）。

### 4.1 命令 1：全量测试

```text
[ERROR] Tests run: 29, Failures: 20, Errors: 0, Skipped: 0
```

退出码 1 属预期（20 条未实现模块用例原本就红）。逐类 surefire：

| 测试类 | Tests run | Failures | 判定 |
|---|---:|---:|---|
| `AuthAcceptanceTest` | 6 | 0 | 绿（原 6 条不变） |
| `AuthEpochAcceptanceTest`（TC-R06b） | 1 | 0 | 绿 |
| `UsernameTruncationUnitTest`（TC-R02b） | 1 | 0 | 绿 |
| `SessionRegistryRaceUnitTest`（TC-R02c） | 1 | 0 | 绿 |
| `AclAcceptanceTest` | 6 | 6 | 红（未实现，预期） |
| `AuditAcceptanceTest` | 4 | 4 | 红（未实现，预期） |
| `CryptoAcceptanceTest` | 4 | 4 | 红（未实现，预期） |
| `FileAcceptanceTest` | 6 | 6 | 红（未实现，预期） |
| **合计** | **29** | **20** | **9 绿 / 20 红 / 0 error** |

### 4.2 命令 2：并发竞争（18080）

```text
base=http://127.0.0.1:18080 attempts=200 user=race_ad2fea7d9e
password change -> 204 b''
immediate /me for 150 pre-change sessions: 150x401, 0xother, max_start=0.145s, max_latency=0.047s
login statuses: {-1: 48, 200: 150, 401: 2}
established old-password sessions: 150
established after change returned: 0
/me checks: 150 checked, 0 not 401
RESULT: PASS
```

与服务端日志核对：无 `ERROR`、无 500。本次 200 并发中 48 次为客户端连接失败（`-1`，发生在 CSRF 预取/建连阶段），实际建立旧口令会话 150 个（施工记录 152 个）；「已建立会话全部 401」「改密返回后新建 0 个」两条判定均成立。

### 4.3 命令 3：32/33 字符用户名

```text
base=http://127.0.0.1:18080 username=t33f4da2e326302880bae57f8cf7a814 length=32
register(32) -> 201
login exact 32 chars -> 200 (expect 200)
login 33+ chars alias -> 401 (expect 401)
RESULT: PASS
```

### 4.4 静态核对

| 断言 | 复核结果 |
|---|---|
| 1 R-1 | `authenticate` 先 `currentEpoch(username)` 再 `findByUsername`；`changePassword` 在 `updatePasswordHash` 之后 `bumpEpoch`；`signIn` 在 `runWithUserLock(user.id())` 内比对，不一致抛 401，且该路径在 `getSession/changeSessionId/saveContext/register` 之前，未建会话、未写上下文。TC-R06b 绿。 |
| 2 R-2 | `register` 与 `invalidateAll` 均 `synchronized(lockFor(userId))`；TC-R02c 绿；修复前红日志显示 `invalidate()` 未被调用、残留桶仍在。 |
| 3 R-3 | 查库用未截断 `username`；`truncate` 只用于 throttle key 与审计名截断；`length > 32` 分支在查库/BCrypt/throttle 之前直接 401（复用既有 401 正文，无新状态码）；手工 33 字符 401、32 字符 200。 |
| 4 原有 26 条 | 原 6 绿（`AuthAcceptanceTest` 6/6）+ 原 20 红（Acl/Audit/Crypto/File = 6+4+4+6）全部保持；新增 3 条绿。 |
| 5 范围 | `git show --name-status 44a79a5`：4 个主代码修改 + 2 个新增类 + 3 个新增测试 + 文档；`pom.xml`、`db/**`、`10-spec.md`、`20-eval-cases.md`、`00-intent.md`、`docs/uml/**`、`SecurityConfig` 均 0 diff；无新依赖、无新状态码。 |
| 6 先失效后移除 | `invalidateAll`：`get` → 逐个 `invalidate()` → `finally { remove(userId, sessions) }`；符合 §8-a 的「先失效后移除 / try-finally」。 |
| 7 手工并发 | 见 4.2：150/150 旧会话 401，`established after change returned: 0`。 |
| 8 单实例边界 | `SessionEpochRegistry` 类注释与 `CHANGELOG.md`「已知限制」均写明单实例；多实例需 `users.auth_version`（DDL/CR）。 |

### 4.5 复核发现（不构成打回，供后续卡闭环）

1. **新口令并发登录的已知窗口**（施工已声明）：改密 `UPDATE → bump` 之间或 `invalidateAll` 之前并发的新口令登录，可能被 401，或刚建会话随即被失效；重试即可。TC-R06b 只覆盖旧口令方向，未覆盖新口令方向。
2. **`invalidateAll` 的 `finally` 仍会在“非 `IllegalStateException` 中途异常”时移除整张用户 Map**：§8-a 的字面要求（先失效后移除/try-finally）已满足，但该异常路径下剩余会话仍会失去追踪；代码注释「must not leave the remaining sessions untracked」与 finally 的实际效果不完全一致。建议 P4-③ 前把 `remove` 改为只移除已成功失效的条目（或异常时不 remove）。
3. **手工并发脚本的 48/200 连接失败**（环境并发限制，非服务端 500）；实际样本 150 个会话，结论不受影响。
4. epoch 内存态、条目不淘汰、>32 不参与 throttle、脚本在 `target/` 不入库——均已在风险自述/CHANGELOG 声明，属已接受取舍。

### 4.6 逐项结论（复核窗口建议）

| 断言 # | 1 | 2 | 3 | 4 | 5 | 6 | 7 | 8 |
|---|---|---|---|---|---|---|---|---|
| 复核建议 | 通过 | 通过 | 通过 | 通过 | 通过 | 通过（附 §4.5-2 观察） | 通过 | 通过 |

> 以上为复核窗口的技术结论；§二「你判」列与 §五签字栏已由签字人于 2026-11-25 确认通过。

## 五、签字栏

```text
审计结论：☑ 通过    ☐ 打回

若打回，违反的是哪一条（填断言编号 + 红线）：
____不适用（本次通过）____

签字人：Daybreak    日期：2026-11-25
```

> 复核窗口只允许改：`docs/reviews/**`、`docs/00-progress.md` §3、`docs/30-ai-log.md`；不得改业务代码、测试、`10-spec.md`。
> 签完按 [00-kickoff.md](../00-kickoff.md) §3.4 输出【复核回执】给中台。
