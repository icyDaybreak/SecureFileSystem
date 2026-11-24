# 子会话开局卡与交接规范

## 0. 为什么要有这个文件

每个子会话都是"失忆"的：它看不到别的会话的聊天记录。跨会话能传的只有两样东西：

1. **仓库里的文件**（`docs/`、源码、`git log`）
2. **你手动贴进新会话的开局卡**

所以规矩只有一条：**每一步自带上下文，干完必须把结果写回文件。**

---

## 1. 开局卡模板

新会话第一句话就把这张卡贴进去（`<...>` 换成实际内容）：

```markdown
【步骤卡】<编号> <名称>
目标：<一句话>
必读（按顺序读完再动手）：
1. docs/00-progress.md 的 §0 与对应阶段行
2. <规格 / skill / 相关源码>
允许改动：<精确到文件或目录>
禁止改动：<列出来，默认"其他一律不动">
执行：
1. <动作>
2. <动作>
验收：<命令 + 判定标准，必须真跑>
停下找人：<危险动作清单>
收尾：更新 docs/00-progress.md；追加 docs/30-ai-log.md；git commit；输出交接块
```

**为什么要"允许改动 / 禁止改动"这一行**：这是 02 文档 P4 第 ① 步的原话——"明确允许改哪些文件"。不写清楚，AI 会顺手重构别的模块，出了问题分不清原因。

---

## 2. 交接块模板（子会话最后一条消息必须输出）

```text
【交接】<编号> <名称>
产出：<新增/修改的文件清单>
验收：<命令 + 实际输出，原样贴，不许写"基本通过">
遗留：<没做完、没验证、待签字的，写清楚>
下一步：<建议下一张卡做什么>
```

> 子会话里聊了什么不重要，这段交接块才是能带回总进度会话的东西。

---

## 3. 四条硬规矩

1. **一个子会话只做一张卡**。做不完写进"遗留"交回，不要顺手多做一步。
2. **验收命令必须真跑**，输出原样贴。跑不过不许说"应该没问题"。
3. **危险动作停下来找人**：认证授权核心逻辑、密钥、DDL/删数据、依赖升级、改测试迁就实现——不许 AI 自己决定（见 02 文档第 4 节）。
4. **装软件 / 动系统由人在自己的终端做**。agent 会话的文件沙箱只允许写工程目录（11-23 实测：`~/.m2`、`C:\dev`、`%LOCALAPPDATA%` 全部 Permission denied，`winget` 在会话里也调不起来）。工具链因此装在工程内 `.tools/`，由用户跑一次脚本；agent 只做工程侧和验收。

---

## 4. 开局卡

### 已完成

| 阶段 | 结论 | 证据 |
|---|---|---|
| P0 环境 | ✅ 4/4 | `.tools/` 工具链；`tools/mvn package` 通过；`sfs_app` 可连；git 就绪 |
| P1 需求 | ✅ 34/34 可验收 | `docs/00-intent.md`：34 R / 8 NFR / 13 S / 追溯矩阵 |
| P2.5 UML | ✅ 6 张 | `docs/uml/`（用例/部署/类/包-架构/登录时序/下载时序）；活动图、状态图未做 |
| P2 规格 | ✅ 复核通过 | `10-spec.md`、`db/V1__`、`20-eval` 47 条、skill 6 段 6 红线、26 个红测试 |

遗留（P3/P4 处理）：`db/V1__` 未执行；`SFS_MASTER_KEY` 未生成；`forkCount=0` 待 P7 前迁出 pom。

---

### 已完成：P3 骨架 ✅（11-24，复核通过）

| 项 | 结果 |
|---|---|
| 构建 | `target/secure-file-system-0.1.0-SNAPSHOT.jar`，`Main-Class: JarLauncher` / `Start-Class: com.sfs.SfsApplication` |
| 运行 | `/health` → 200 `{"status":"UP"}`；`/api/no-such` → 404 JSON；页面 404 无堆栈；安全头 5 项齐全 |
| 测试 | 26/26 红、0 error（业务未实现，预期） |
| 依赖 | mybatis-spring-boot-starter 3.0.5 / mybatis 3.5.19 / mysql-connector-j 9.7.0，单版本 |
| 复核修正 | `web/` 拆成 `controller/` + `dto/`，对齐 10-spec §8.1；重验证通过 |

---

### 下一张：P4-① 用户与认证

```markdown
【步骤卡】P4-① 用户与认证
目标：让 `AuthAcceptanceTest` 的 6 条从红转绿；其余 20 条保持红。不碰文件/权限/加密/审计（只留最小登录审计）。

必读：
1. docs/00-progress.md §0、§1 的 P4-① 行、§2.1 的 6 个待改点
2. docs/10-spec.md §3（/api/auth/* 接口与错误码）、§5（会话/CSRF/限速）、§6（安全头）、§8.2（配置键）
3. docs/20-eval-cases.md 的 TC-R01/02/04/05/06/08 + TC-S02/S09/S11
4. .ai/skills/java-secure-file-system.md 红线（尤其"权限判断必须在 service 层"）
5. 02-整体工作流程.md P4 的 6 步循环

允许改动：
- src/main/java/com/sfs/{controller,service,mapper,entity,dto,security,audit,config}/**
- src/main/resources/mapper/*.xml（新建）
- src/main/resources/application.yml（收紧数据源必填）
- docs/00-progress.md、docs/30-ai-log.md、CHANGELOG.md

禁止改动：
- **src/test/**：一条断言都不许改**（改测试=自己发合格证，需单独审批）
- docs/10-spec.md、docs/20-eval-cases.md、docs/00-intent.md、docs/uml/**、db/**、01/02/03

执行（按 10-spec 实现，架构约束：controller 不得直接依赖 mapper）：
1. 收口 §2.1 的 4 项：数据源 URL/username/password 改必填（去掉默认）、异常补 400/429、首个 UserMapper（XML + 参数绑定）、SecurityConfig 换真实链（会话 + CSRF + 登录限速，保留 P3 安全头）
2. entity/User、mapper/UserMapper、service/AuthService
3. 注册：用户名 4–32、口令 ≥8 且含字母与数字；BCrypt cost 10；成功 201 `{id,username,role}`
4. 登录：参数绑定查用户 → 锁定判断 → BCrypt → 成功后**更换会话标识** → 失败计数；5 次锁 5 分钟、第 6 次起 429
   - 用户名不存在也照样计数（`login_throttle`，LRU 上限 10000），429 节奏一致
   - "不存在"与"口令错"的响应状态码与正文**逐字节一致**
5. 退出：invalidate → 204
6. 改密：验旧口令 → 更新哈希 → 该用户所有会话失效
7. 未登录拦截：`/api/**` 除 `/api/auth/register|login` 与 `/health` 外一律 401；页面 302 到登录页
8. 最小审计：`audit/AuditWriter` 接口 + DB 实现，只写 LOGIN_SUCCESS / LOGIN_FAILURE / LOGIN_LOCKED / LOGIN_DENIED；字段照 10-spec §5.4；**不记口令**
9. 跑测试

验收（全绿才算完）：
- `tools/mvn -q test -Dtest=AuthAcceptanceTest` → 6/6 绿
- `tools/mvn -q test` → 26 条中 6 绿、20 红、**0 error**（不许为了绿改测试）
- 手工：错误口令与不存在用户名各 5 次，响应逐字节相同（TC-S11）
- 登录成功前后 Session id 不同（会话固定防护）
- 密钥/口令字面量 0 处；日志与异常页无口令
- 启动后 `/health` 仍 200

停下找人：
- **认证判定属审批清单第 1 条**：提交前在交接块附"待评审摘要"（改了哪些文件、关键判定在哪几行、为什么这样选）
- 任何超出 10-spec 的方案（JWT/OAuth/验证码/记住我）必须先问
- 改测试、改 10-spec 一律不许

收尾：
- 更新台账 §0/§1/§2、追加 ai-log、同步 CHANGELOG
- git commit -m "feat: P4-1 认证（注册/登录/锁定/会话）"
- 输出交接块
```
