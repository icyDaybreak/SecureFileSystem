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
| 1 | 旧口令通过验证的登录，不能在“改密 → 批量失效”之后登记会话；`signIn` 不一致时**不建会话、不写 SecurityContext**，直接 401 | `AuthService.authenticate`（先读 epoch）+ `changePassword`（update 后 bump）+ `SessionAuthManager.signIn`（锁内比对） | ✅ TC-R06b 先红后绿 | |
| 2 | `register` 与 `invalidateAll` 用同一把用户锁，并发下不产生孤立 Map / 逃逸会话 | `ActiveSessionRegistry.register/invalidateAll` + `SessionEpochRegistry.lockFor` | ✅ TC-R02c 先红后绿 | |
| 3 | 登录查库用**未截断**的 normalized 用户名；`truncate` 只用于 throttle key；>32 字符按统一 401 处理（不新增状态码） | `AuthService.authenticate` 的 `findByUsername(username)` 与 `MAX_USERNAME_LENGTH` 分支 | ✅ TC-R02b 先红后绿 + 手工 33 字符 PASS | |
| 4 | 现有 26 条测试结果不变：全量 29 = 9 绿 / 20 红 / 0 error；Auth 6/6 仍绿 | 命令 1 的 surefire 汇总 | ✅ 实测 | |
| 5 | 无 DDL、无新依赖、无新状态码；未改 10-spec / 20-eval / intent / db / uml / pom / 现有测试断言 | `git show --stat`、`git status`、`pom.xml`/`db/` 无 diff | ✅ 仅允许清单内 4 改 2 新增 + 3 测试 | |
| 6 | `invalidateAll` 改为**先失效后移除**（复核 §8 附加项 a） | `ActiveSessionRegistry.invalidateAll` 的 `try/finally` | ✅ | |
| 7 | 手工并发：改密同时用旧口令登录 200 次；改密返回后 1 秒内旧会话 `GET /api/auth/me` 全部 401 | 命令 2 输出 | ✅ 152/152 401，0 个改密后会话 | |
| 8 | 单实例假设已写明；多实例升级路径（epoch 搬 DB 列）未在本卡做 | `SessionEpochRegistry` 类注释、CHANGELOG | ✅ 文档已写 | |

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

## 四、签字栏

```text
审计结论：☐ 通过    ☐ 打回

若打回，违反的是哪一条（填断言编号 + 红线）：
________________________________________________

签字人：__________________    日期：____________
```

> 复核窗口只允许改：`docs/reviews/**`、`docs/00-progress.md` §3、`docs/30-ai-log.md`；不得改业务代码、测试、`10-spec.md`。
> 签完按 [00-kickoff.md](../00-kickoff.md) §3.4 输出【复核回执】给中台。
