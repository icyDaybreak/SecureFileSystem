# P6-0：D-01 修复证据（认证审计 fail-open）

- 缺陷号：D-01（登记见 `docs/evidence/defects.md`）
- 修复范围：`src/main/java/com/sfs/service/AuthService.java` 的 5 处审计调用
- 回归用例：`src/test/java/com/sfs/acceptance/AuditAuthFailClosedTest.java`（类名保留，P5 证据指针不失效）
- 结论：先红（2 失败）→ 修复 → 后绿（2 通过）；全量 90/90 绿、0 error、0 skipped

## 1. 缺陷最小复现（改造前，红色基线）

命令（`target/test-env.sh` 注入四项环境变量）：

```text
set -a; . target/test-env.sh; set +a
MSYS_NO_PATHCONV=1 cmd.exe /c "tools\mvn.cmd -q -Dtest=AuditAuthFailClosedTest -DfailIfNoTests=false test"
```

输出（`target/p6-d01-red.log:172-198`，逐字摘录）：

```json
[ERROR] Tests run: 2, Failures: 2, Errors: 0, Skipped: 0, Time elapsed: 8.335 s <<< FAILURE! -- in com.sfs.acceptance.AuditAuthFailClosedTest
[ERROR] com.sfs.acceptance.AuditAuthFailClosedTest.wrongPasswordAndLockedAccountKeepTheirStatusWhenAuditWriterThrows -- Time elapsed: 1.192 s <<< FAILURE!
java.lang.AssertionError: Status expected:<401> but was:<500>
[ERROR] com.sfs.acceptance.AuditAuthFailClosedTest.validLoginStillSucceedsWhenAuditWriterThrows -- Time elapsed: 0.247 s <<< FAILURE!
java.lang.AssertionError: Status expected:<200> but was:<500>
[ERROR]   AuditAuthFailClosedTest.validLoginStillSucceedsWhenAuditWriterThrows:77 Status expected:<200> but was:<500>
[ERROR]   AuditAuthFailClosedTest.wrongPasswordAndLockedAccountKeepTheirStatusWhenAuditWriterThrows:102 Status expected:<401> but was:<500>
[ERROR] Tests run: 2, Failures: 2, Errors: 0, Skipped: 0
```

口径：注入 `@Primary AuditWriter`（`event -> { throw new IllegalStateException("D-01 regression injection: audit store unavailable"); }`），
再走真实 HTTP 语义（MockMvc）登录。改造前 `AuthService` 直连 `AuditWriter`，异常穿透到 `GlobalExceptionHandler` → 500；
因此"正确口令登录"与"错误口令 401"两条路径都被审计故障污染。

## 2. 修复方式（单一写入入口）

`AuthService` 不再注入 `AuditWriter`，改为注入 `AuditService`，5 处写入全部改走
`AuditService.record(9 参重载)`——该方法内部已有 `catch (RuntimeException)` fail-open 包装
（`src/main/java/com/sfs/service/AuditService.java:129-144`，告警文案 `audit write failed action=… result=… class=…`）。

改动清单（`git diff --stat`）：

```text
 src/main/java/com/sfs/service/AuthService.java     |  36 ++--
 .../sfs/acceptance/AuditAuthFailClosedTest.java    | 182 ++++++++++++++-------
 .../acceptance/AuditFailOpenAcceptanceTest.java    |   8 +-
 .../com/sfs/unit/UsernameTruncationUnitTest.java   |   6 +-
 src/test/resources/P4-cleanup-B-scope-baseline.txt |   2 +-
```

- `src/main` 仅 `AuthService.java` 一处：认证判定（epoch 先读、锁内查库、429/401、BCrypt 计数、
  `changeSessionId` 协作）**0 改动**，只把 `auditWriter.write(new AuditEvent(...))` 换成
  `auditService.record(...)`（`logout` / `auditSuccess` / `auditFailure` / `auditLocked` / `auditPasswordChange`）。
- 脱敏仍在 `AuthService` 侧先做（`auditActorName` / `safeSourceIp` / `safeUserAgent`），`AuditService` 的二次清洗幂等，事件内容与改造前一致。
- `AuditFailOpenAcceptanceTest` 仅改 Javadoc（原"认证事件 fail-closed"的说明已过期），断言 0 改动。
- `UsernameTruncationUnitTest` 仅改构造装配（多包一层 `new AuditService(auditWriter, mock(AuditLogMapper.class))`），断言 0 改动。
- `P4-cleanup-B-scope-baseline.txt:83` 的 `AuthService.java` 哈希随文件更新（`ee4045f6…` → `1ee9452e…`），
  这是 B-08 范围守卫的既有机制（P5 对 `logback-spring.xml` 同样只更新一行）；守卫本身未放宽。

## 3. 修复后（绿色）

命令同上，输出（`target/p6-d01-green.log`）：

```text
name="com.sfs.acceptance.AuditAuthFailClosedTest" … tests="2" errors="0" skipped="0" failures="0"
name="com.sfs.unit.UsernameTruncationUnitTest"    … tests="1" errors="0" skipped="0" failures="0"
name="com.sfs.acceptance.AuditFailOpenAcceptanceTest" … tests="1" errors="0" skipped="0" failures="0"
name="com.sfs.unit.AuditFailOpenTest"             … tests="4" errors="0" skipped="0" failures="0"
```

同一日志中的 fail-open 告警计数（证明审计故障确实被吞掉、请求未被阻断）：

```text
      1 audit write failed action=FILE_DOWNLOAD result=SUCCESS class=IllegalStateException
      1 audit write failed action=FILE_UPLOAD result=FAILURE class=DataAccessResourceFailureException
      5 audit write failed action=LOGIN_FAILURE result=FAILURE class=IllegalStateException
      1 audit write failed action=LOGIN_LOCKED result=DENIED class=IllegalStateException
      1 audit write failed action=LOGIN_SUCCESS result=SUCCESS class=IllegalStateException
```

口径：`grep -oE "audit write failed action=[A-Z_]+ result=[A-Z]+ class=[A-Za-z]+" … | sort | uniq -c`。
`LOGIN_SUCCESS` 1 条来自"正确口令登录仍 200"用例，`LOGIN_FAILURE` 5 条 + `LOGIN_LOCKED` 1 条来自
"5 次错口令 401 + 第 6 次 429"用例——两条回归各自独立地穿过了 fail-open 路径。

## 4. 行为对调（前后对照）

| 场景（AuditWriter 抛 IllegalStateException） | 改造前 | 改造后 | 断言位置 |
|---|---|---|---|
| 正确口令登录 | **500** | **200** + `audit write failed action=LOGIN_SUCCESS` 告警 | `AuditAuthFailClosedTest:65` |
| 错误口令登录（第 1–5 次） | **500** | **401**（`AUTHENTICATION_FAILED`） | `AuditAuthFailClosedTest:90` |
| 第 6 次（已锁定，口令正确） | **500** | **429**（锁定提示） | 同上 |

P5 特征化断言 `status().isInternalServerError()` 已删除，替换为 `isOk()`/`isUnauthorized()`/`isTooManyRequests()`；
方法名由 `validLoginReturns500WhenAuditWriterThrows` 改为 `validLoginStillSucceedsWhenAuditWriterThrows`，
避免"名字与预期相反"的误导。

## 5. 全量回归

```text
Tests run: 90, Failures: 0, Errors: 0, Skipped: 0   （22 个测试类，target/surefire-reports/TEST-*.xml 汇总）
```

复算命令：

```text
python - <<'EOF'
import glob,re
t=sum(int(re.search(r'tests="(\d+)"',open(p).read(4000)).group(1)) for p in glob.glob('target/surefire-reports/TEST-*.xml'))
print(t)
EOF
```
