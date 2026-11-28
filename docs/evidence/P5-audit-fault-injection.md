# P5-4b 审计失败注入（fail-open 取舍与提交顺序）

- 来源：P4-⑥ 回执 L6；台账 §2.4 A3
- 结论：**文件/权限事件 fail-open 成立；认证事件 fail-closed，登记缺陷 D-01；审计提交顺序为 REQUIRES_NEW 独立提交（先于业务回滚）**

## 1. 被测结构

| 组件 | 关键行为 |
| --- | --- |
| `AuditService.write` | 闭合词表校验 → `try { writer.write } catch (RuntimeException)`，仅告警 `audit write failed action=… result=… class=…` |
| `DbAuditWriter.write` | `@Transactional(propagation = REQUIRES_NEW)`，只捕获 `DataAccessException` |
| `AuthService` | **直接调用 `AuditWriter`**，无 try/catch（D-01 根因） |
| 文件/权限服务 | 经 `AuditService.record(...)`，受 fail-open 保护 |

## 2. 注入方式

全部在新增测试内，用 `@TestConfiguration @Primary AuditWriter` 替换真实 writer，**不改业务代码**：

```java
@Bean @Primary AuditWriter failingAuditWriter() {
    return event -> { throw new IllegalStateException("P5 fault injection: audit store unavailable"); };
}
```

变体：`FailAfterNConfig` 先放行 5 条写入（保证会话建立），之后全部抛异常。

## 3. 用例与结果

| 用例 | 注入 | 期望 | 实测 |
| --- | --- | --- | --- |
| `AuditFailOpenTest.runtimeExceptionFromWriterIsSwallowed` | 每次抛 `IllegalStateException` | 不冒泡 | ✅ 调用方无异常 |
| `AuditFailOpenTest.dataAccessExceptionFromWriterIsSwallowed` | 抛 `DataAccessResourceFailureException` | 不冒泡 | ✅ |
| `AuditFailOpenTest.eventOutsideClosedVocabularyIsDroppedBeforeTheWriter` | 词表外 action | writer 不被调用 | ✅ `never()` |
| `AuditFailOpenTest.writerReceivesSanitizedWhitelistedFields` | 40 字符 actor、非数字资源 id、300+ 字符 UA 带 CRLF | 截断/净化 | ✅ actor=32、resourceId=null、UA=255 且无 CR/LF |
| `AuditFailOpenAcceptanceTest.uploadDownloadAndListSurviveWriterFailure` | 第 6 条起全失败 | 上传/下载/列表/me 仍 200 | ✅ 201/200/200/200 |
| `AuditAuthFailClosedTest.validLoginReturns500WhenAuditWriterThrows` | 每次抛 | **记录现状** | ❌ 500（缺陷 D-01，见 `docs/evidence/defects.md`） |
| `AuditCommitOrderAcceptanceTest.integrityFailureAuditIsCommittedEvenThoughTheRequestFails` | 无注入，篡改密文 | 409 + 审计行仍提交 | ✅ `INTEGRITY_FAILURE` +1 |

## 4. 提交顺序（实测推断）

```text
下载请求
  ├─ 业务事务开始（FileService.download @Transactional）
  ├─ GCM 认证失败 → 先写审计：INTEGRITY_FAILURE（REQUIRES_NEW → 立即独立提交）
  ├─ 抛 ApiException(409) → 业务事务回滚（无业务写入可回滚）
  └─ 响应 409；审计行已在库（另开连接、另开事务）
```

证据：同一测试内 `COUNT(audit_logs WHERE action='INTEGRITY_FAILURE' AND actor_name=?)` 在 409 之后 +1。

取舍结论：

- **先审计后业务 / 独立事务** → 拒绝类事件即使业务回滚也留痕（合规优先），代价是“审计已记、业务失败”可能多记（记为拒绝，语义正确）。
- **fail-open 只包住非认证事件** → 审计库故障时文件面仍可用；认证面被 D-01 打成 500，属实现遗漏而非设计选择。
- 未观察到“业务提交成功但审计丢失”的路径（writer 正常时同请求内先写后提交）；若 DB 审计表写失败，`AuditService` 吞掉 → 业务成功、审计缺失，这是 fail-open 的已知代价（可观测性下降，不阻断业务）。

## 5. 复跑

```bash
set -a; . target/test-env.sh; set +a
MSYS_NO_PATHCONV=1 cmd.exe /c "tools\mvn.cmd -q -Dtest=AuditFailOpenTest,AuditFailOpenAcceptanceTest,AuditAuthFailClosedTest,AuditCommitOrderAcceptanceTest test"
```

## 6. 证据

- 测试源码：`src/test/java/com/sfs/unit/AuditFailOpenTest.java`、
  `src/test/java/com/sfs/acceptance/AuditFailOpenAcceptanceTest.java`、
  `src/test/java/com/sfs/acceptance/AuditAuthFailClosedTest.java`、
  `src/test/java/com/sfs/acceptance/AuditCommitOrderAcceptanceTest.java`
- surefire：`target/surefire-reports/`
