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

## 3. 角色、流转与硬规矩

### 3.1 三个角色（P4-② 起生效；P4-① 例外，见 3.7）

| 角色 | 谁 | 只负责 | 不负责 |
|---|---|---|---|
| **中台** | 总进度会话 | 发卡、记账、推进阶段、维护台账 | **不做认证/授权类技术判定，不代签** |
| **施工** | 子会话 | 实现 + 自测 + 写审计表 + 交复核包 | 不自签、不宣布“通过” |
| **复核** | 单独会话（审计员） | 跑检查、写复核文档、出**技术结论**、等人确认 | 不改业务代码/测试/spec、**不得自签** |

### 3.2 流转（中台只做信封）

```text
中台（一次发两张：施工卡 + 复核卡）
   │
   ├─ 施工卡 --> 施工窗口 --复核包--> 中台（校验，不改写）
   └─ 复核卡（已开好）--> 用户 --> 复核窗口
复核窗口 --审计表 + 技术结论--> 人确认 --签--> 复核回执 --> 中台（只记账 + 发下一张）
```

- **复核包 = 施工交底**：命令、变更、风险、遗留，全部由施工写。
- **复核卡 = 中台开的派工单，与施工卡同时开**：命令直接取施工卡的验收段；施工的复核包必须逐字复述同一批命令，不一致时以复核卡为准并要求说明。中台不得改写、增删、加解读。
- **复核窗口的输入 =【复核卡】+【复核包】，两段一起贴**：
  - 卡给判据（卡号、必跑命令、交付物、禁止项）；
  - 包含事实（commit、变更摘要、风险自述、遗留）；
  - **缺一不可**：只贴卡，复核窗口不知道施工改了什么；只贴包，复核窗口没有判据与编号。
- **复核回执 = 复核窗口交回**：必须人签字之后才生成。
- 中台不经手技术内容：不判断命令对不对、不评价结论；只校验格式、记账、发下一张卡。

### 3.3 复核包（施工窗口最后一条必须输出）

```text
【复核包】<卡号> <模块>
卡号：P4-2
commit：<7 位以上 sha>
审计表：docs/reviews/<卡号>-审计表.md
命令：
- <完整命令原文> → <期望关键输出行>
变更摘要：
- <≤10 行>
风险自述：
- <没有就写“无”>
遗留：
- <≤5 条；没有就写“无”>
```

### 3.4 复核卡（中台发给复核窗口）

> **谁开：中台，和施工卡一起开。** 这是“派工单”，不是技术评审——`必跑命令` 取自施工卡的验收段，复核包只能复述、不能改判据。
>
> **怎么用**：新开一个会话，**先贴本卡，紧接着原样贴施工的【复核包】**，两段之间不要加解释。缺复核包时，复核窗口应直接回“缺复核包”并停止。
>
> 粘贴示意：
>
> ```text
> 【复核卡】P4-3 访问控制
> 卡号：P4-3
> ...
>
> 【复核包】P4-3 访问控制
> 卡号：P4-3
> commit：...
> ...
> ```

```text
【复核卡】<卡号> <模块>
卡号：P4-2
被复核：<commit>
审计表：docs/reviews/<卡号>-审计表.md
必跑命令：
- <命令原文> → <期望>
交付物（缺一不可）：
1) 复核文档（审计表）：逐项结论 ✅/❌/⚠️ + 证据 + 遗留，**签字栏留空**
2) 技术结论：建议通过 / 建议打回 / 证据不足（写在文档末尾）
禁止：代签、直接写“通过”、把“用户授权”当成已签、只出回执不出文档
流程：出文档 → 等人确认 → 才生成【复核回执】
```

### 3.5 复核回执（复核窗口最后一条必须输出）

```text
【复核回执】<卡号> <模块>
卡号：P4-2
审计表：docs/reviews/<卡号>-审计表.md
结论：通过 | 打回 | 证据不足
签字：<姓名> / <YYYY-MM-DD>
授权：<人工确认时的原话，逐字引用>
落盘：<本次签字提交的 sha>
证据：
- <命令原文> → <原样贴的关键行>
遗留：
- <≤5 条，附闭环时点；没有就写“无”>
下一步：
- <一句话>
```

### 3.6 硬规矩

1. **一个子会话只做一张卡**。做不完写进“遗留”，不要顺手多做一步。
2. **验收命令必须真跑**，输出原样贴。跑不过不许说“应该没问题”。
3. **危险动作停下来找人**：认证授权核心逻辑、密钥、DDL/删数据、依赖升级、改测试迁就实现——不许 AI 自己决定。
4. **技术内容由施工直接给，中台只做信封**：开复核卡时，命令/风险/遗留必须原样复制复核包，不得自行增删或改写判据；复核结果由复核窗口直接写台账 §3。
5. **复核窗口写权限**：只允许 `docs/reviews/**`、`docs/00-progress.md` §3、`docs/30-ai-log.md`；不得改业务代码、测试、`10-spec.md`。
6. **复核窗口不得自签**：
   - 只能写“技术结论”，审计表签字栏必须留 `☐`；
   - 必须等人明确说“签 / 打回”后，才能把结论落成回执；
   - 回执的 `授权：` 必须逐字引用人的原话；
   - **AI 不得把自己的推断写成“人工已确认”**。
7. **给用户的命令一律用 PowerShell**：`tools/` 下提供 `.ps1` / `.cmd`；只能 bash 的必须标注。
8. **装软件 / 动系统由人自己做**：沙箱只允许写工程目录；工具链在 `.tools/`，由用户跑脚本。

### 3.7 P4-① 例外

P4-① 的审计表已建（`docs/reviews/P4-1-认证审计表.md`），已按“授权代录”签完；从 P4-② 起一律按 3.4 → 3.5 走。

### 3.8 格式校验与退回（中台执行：`tools/check-handoff.ps1`）

**中台收到复核包/回执，先跑校验再读内容。**

```powershell
.\tools\check-handoff.ps1 -Path .\handoff.txt
```

| 校验项 | 规则 |
|---|---|
| 类型头 | 首行必须是 `【复核包】` 或 `【复核回执】` |
| 卡号 | `P<阶段>-<序号>`，且与台账 §1 行一致 |
| 必填键 | 见 3.3 / 3.5，缺一即失败 |
| 结论枚举 | 只能 `通过` / `打回` / `证据不足` |
| 审计表已签 | 回执引用的审计表必须存在，且含 `☑ 通过` 与非空 `签字人：` |
| 授权原话 | `授权：` 非空，且不得是“AI/模型/助手/系统” |
| 签字人 | 不得是 AI / 模型 / 助手 / 系统 |
| 长度 | 变更摘要 ≤10 行；遗留 ≤5 条 |
| 证据 | 必须含 `命令原文 → 关键输出行`；只写“全部通过”即退回 |

**退回话术**：`退回：缺 <键名>` / `退回：审计表未签字` / `退回：卡号与台账不符`。退回不产生台账变更。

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

### 已完成：P4-① 用户与认证 ✅（11-25 签字，授权代录）

| 项 | 结果 |
|---|---|
| 认证 | 注册 / 登录 / 锁定 / 退出 / 改密 / 未登录拦截；BCrypt cost 10；`changeSessionId` |
| 会话 | 改密失效该用户全部会话；登出 204；30 分钟空闲超时 |
| 限速 | 5 次锁 5 分钟；未知用户名走同一套 LRU 节奏；401/429 响应逐字节一致 |
| 测试 | Auth 6/6 绿；全量 26 = 6 绿 / 20 红 / 0 error |
| 评审 | AI 预审通过；**认证审批 #1 待你签字**（`docs/reviews/P4-1-认证审计表.md`），未签前 P4-② 不开工 |

---

### 已完成：P4-1-fix 竞态与截断修复 ✅（11-25，复核签字通过）

> 依据：[docs/reviews/P4-1-并发安全复核.md](reviews/P4-1-并发安全复核.md) 的 R-1 / R-2 / R-3。
> 流程：本卡做完 → 输出复核包 → 贴进**复核窗口** → 人签字 → 复核回执回中台。中台不参与技术判定。

```markdown
【步骤卡】P4-1-fix 竞态与用户名截断修复
目标：修掉 R-1（旧口令登录逃过改密）、R-2（register/invalidateAll 竞态）、R-3（登录截断别名）；
      先写红测试再改实现；现有 26 条测试结果保持不变。

必读：
1. docs/reviews/P4-1-并发安全复核.md 的 §3（时序）、§5（方案 B）、§7（测试）、§10（截断）
2. src/main/java/com/sfs/service/AuthService.java、security/SessionAuthManager.java、security/ActiveSessionRegistry.java
3. docs/00-kickoff.md §3（复核包/复核回执格式）

允许改动：
- src/main/java/com/sfs/security/SessionEpochRegistry.java（新建）
- src/main/java/com/sfs/security/SessionAuthManager.java、ActiveSessionRegistry.java
- src/main/java/com/sfs/service/AuthService.java
- src/main/java/com/sfs/controller/AuthController.java（仅传参）
- src/main/java/com/sfs/dto/AuthResult.java（新建，承载 user + epoch）
- src/test/java/com/sfs/{acceptance,unit}/**（**只许新增**，不许改任何现有断言）
- docs/00-progress.md、docs/30-ai-log.md、CHANGELOG.md、docs/reviews/P4-1-fix-审计表.md（新建）
禁止改动：docs/10-spec.md、docs/20-eval-cases.md、docs/00-intent.md、db/**、docs/uml/**、pom.xml、其他模块

实现约束（方案已定，不要再选别的）：
1. 新增 SessionEpochRegistry：按 normalized username 存 epoch（AtomicLong）+ 每用户锁（条带 256 把即可）
2. AuthService.authenticate：进入后**先读 epoch，再查用户**；返回 AuthResult(user, epoch)
3. AuthService.changePassword：更新哈希 → **bump epoch**（在 update 之后）→ 返回；失效仍由 Controller 调 invalidateAll
4. SessionAuthManager.signIn(AuthResult)：在 registry 的用户锁内比对 epoch；
   不一致 → 不建会话、不写 SecurityContext，直接 401（fail-closed）；一致 → changeSessionId + saveContext + register
5. ActiveSessionRegistry：register 与 invalidateAll 用**同一把用户锁**；invalidateAll 改为**先失效后移除**（顺带修附加项 a）
6. R-3：findByUsername 用**未截断**的 normalized 用户名；truncate 只用于 throttle key；
   登录用户名长度 >32 直接按 401 处理（不新增状态码，避免多一种可观测差异）
7. 不加 DDL、不加依赖、不改 SecurityConfig 的授权规则

先写测试（应为红）再实现：
- TC-R06b（acceptance）：authenticate(旧口令) 成功 → changePassword → invalidateAll → signIn(该结果) 必须 401
- TC-R02b（unit）：注册 32 字符用户，用“该 32 字符 + 额外字符”登录 → 401
- TC-R02c（unit）：register 与 invalidateAll 并发（CountDownLatch 卡在 put 前）→ 断言 registry 中不残留该用户会话、无孤立 Map

验收（全绿才算完）：
- 新增 3 条测试通过
- tools/mvn.cmd -q test → 29 条 = 9 绿 / 20 红 / 0 error（原有 26 条结果不变）
- 手工并发脚本（放 target/，gitignore）：改密同时用旧口令并发登录 200 次，
  改密返回后 1 秒内所有旧口令会话 GET /api/auth/me → 全部 401
- 无 DDL、无新依赖、无新状态码

停下找人：改现有测试断言、加依赖、加 DDL、动 10-spec、任何超出上面清单的改动

收尾：
- 更新台账 §0/§1/§2、ai-log、CHANGELOG
- 新建 docs/reviews/P4-1-fix-审计表.md（含“人必须亲自跑”的 3 条命令与签字栏）
- git commit -m "fix: P4-1 认证竞态与用户名截断"
- 按 00-kickoff §3.3 输出【复核包】
```

### 已用完：P4-1-fix 复核卡（留档）

```markdown
【复核卡】P4-1-fix 竞态与用户名截断
被复核：<施工会话给出的 commit>
审计表：docs/reviews/P4-1-fix-审计表.md
必须亲自跑的：
  1. .\tools\mvn.cmd -q test              → 9 绿 / 20 红 / 0 error
  2. 并发脚本（审计表里给路径）             → 旧口令会话全部 401
  3. 33 字符用户名登录（审计表里给命令）     → 401
逐项结论写在审计表中；签字后直接改：
  docs/00-progress.md §3（审批项）、docs/30-ai-log.md
只允许改：docs/reviews/**、docs/00-progress.md §3、docs/30-ai-log.md
完成后输出【复核回执】（00-kickoff §3.4）
```

### 下一张：P4-③ 访问控制（施工卡）

```markdown
【步骤卡】P4-③ 访问控制
目标：AclAcceptanceTest 6 条转绿；补 bootstrap admin 与 R-07 禁用即时生效；按 A1=A 完成 CR-002。
      先改文档（CR）再改代码；现有测试一条断言都不许动。

必读：
1. docs/00-progress.md §0、§1 的 P4-③ 行、§2.2-D（会话快照问题）、§3 第 10 项
2. docs/reviews/P4-2-审计表.md §4.6（A1 决策）与 §4.7（B1/B2/B3 非阻断，不在本卡）
3. docs/10-spec.md §3.2（错误码/未知路由）、§3.4（授权接口）、§8.3（bootstrap admin）
4. docs/20-eval-cases.md TC-R07 / R11 / R18 / R19 / R20 / R21 / R22
5. src/test/java/com/sfs/acceptance/AclAcceptanceTest.java（只读）
6. docs/templates/变更管理与发布检查单.md、docs/changes/CR-001-数据库脚本分层.md（格式示例）

允许改动：
- 新建 docs/changes/CR-002-未知路径口径.md、docs/reviews/P4-3-审计表.md（施工只建空表，结论由复核窗口写）
- docs/10-spec.md：仅 §3.2 未知路由一行 + 对应附录行
- docs/20-eval-cases.md：仅 TC-R11
- docs/00-progress.md：仅 §1 的 P3 验收行
- src/main/java/com/sfs/{security,service,mapper,controller,entity,dto}/**
- src/main/resources/mapper/PermissionMapper.xml（新建）、application.yml（bootstrap admin 两个键）
- src/test/**（**只许新增**）
- docs/30-ai-log.md、CHANGELOG.md
禁止改动：db/**（本卡无 DDL）、pom.xml、01/02/03、docs/00-intent.md、docs/uml/**、其他模块

执行（先 1 后其余，每步编译 + 相关测试）：
1. CR-002（决策 A，已由签字人于 11-25 定）：
   - 非 API 未知路径：已登录 → 403；未登录 → 302 /login
   - API 未知路径：仍 404 JSON（保持现状）
   - 改 10-spec §3.2、TC-R11 判据（“不含对象字节；403/302/404 均可”）、台账 P3 验收行
   - 新增测试：已登录 GET /objects/xxx → 403；未登录 → 302；已登录 GET /api/no-such → 404 JSON
2. bootstrap admin（10-spec §8.3）：启动时若 sfs.bootstrap-admin.username/password 均非空且用户不存在 → 建 ADMIN（BCrypt cost 10）；不写日志；
   口令只从环境变量/配置读，禁止写入仓库
3. R-07 禁用即时生效：每请求校验 users.status（可短 TTL 缓存，默认直查）；禁用后下一请求 → 401，并清理该用户会话
4. 授权接口：
   - POST /api/files/{id}/permissions（granteeUsername, permission, expiresAt?）
   - DELETE /api/files/{id}/permissions/{granteeId}
   - 仅所有者可授予；接收者必须存在且启用；接收者不可转授；同一接收者重复授予按 spec 处理
5. 权限判定：owner / 有效 VIEW / 有效 DOWNLOAD；admin 不可读取文件内容（403），但可管理
6. 列表与详情：仅本人 + 被授权；过期/撤销后下一次访问即 403
7. 跑测试

验收（全绿才算完）：
- AclAcceptanceTest 6/6 绿
- 新增 A1 与 R-07 测试绿
- tools/mvn.cmd -q test → 0 error；剩余红仅 Audit 4 + Crypto 3（P4-④/⑤ 未实现）
- 禁用账号后下一请求 401；撤销/过期后下一次访问 403
- 未知路径：已登录 403、未登录 302、API 404 JSON，响应不含对象字节
- 无 DDL、无新依赖

停下找人：任何 DDL；改 10-spec 超出 CR-002 范围；bootstrap 口令进仓库；改现有测试断言

收尾：
- 更新台账 §0/§1/§2、ai-log、CHANGELOG
- git commit -m "feat: P4-3 访问控制（授权/撤销/过期/管理员边界）"
- 按 00-kickoff §3.3 输出【复核包】（审计表路径 docs/reviews/P4-3-审计表.md）
```

### 同批已开：P4-③ 复核卡

```text
【复核卡】P4-3 访问控制
卡号：P4-3
配套输入：下方原样贴施工的【复核包】（含 commit/变更/风险）
被复核：<施工给出的 commit>
审计表：docs/reviews/P4-3-审计表.md
必跑命令（与施工卡验收段一致）：
- .\tools\mvn.cmd -q -Dtest=AclAcceptanceTest test → Tests run: 6, Failures: 0
- .\tools\mvn.cmd -q test → 0 error；剩余红仅 Audit 4 + Crypto 3
- 手工（命令见审计表）：禁用账号后下一请求 401；撤销/过期后下一访问 403；未知路径已登录 403 / 未登录 302 / API 404 JSON
交付物（缺一不可）：
1) 复核文档：逐项 ✅/❌/⚠️ + 证据 + 遗留，**签字栏留空**
2) 技术结论：建议通过 / 建议打回 / 证据不足
禁止：代签、直接写“通过”、把“用户授权”当成已签、只出回执不出文档
流程：出文档 → 等人确认 → 才生成【复核回执】（授权：逐字引用人的原话）
```

### 已用完：P4-② 复核卡（留档）

```text
【复核卡】P4-2 文件管理
卡号：P4-2
被复核：<施工给出的 commit>
审计表：docs/reviews/P4-2-审计表.md
必跑命令：
- .\tools\mvn.cmd -q test → 期望 Tests run: 29, Failures: 14
- 上传 10MB+1 → 413；.jsp / a.pdf.exe → 400（命令见审计表）
交付物（缺一不可）：
1) 复核文档：逐项 ✅/❌/⚠️ + 证据 + 遗留，**签字栏留空**
2) 技术结论：建议通过 / 建议打回 / 证据不足（写在文档末尾）
禁止：代签、直接写“通过”、把“用户授权”当成已签、只出回执不出文档
流程：出文档 → 等人确认 → 才生成【复核回执】（授权：逐字引用人的原话）
```

### 已完成：P4-② 文件管理 ✅（11-25 复核签字）


```markdown
【步骤卡】P4-② 文件管理
目标：让 `FileAcceptanceTest` 的 6 条转绿 → 全量 12 绿 / 14 红。落盘暂为明文，加密与 SHA-256 留到 P4-④。

必读：
1. docs/00-progress.md §0、P4-② 行、§2.2 的遗留 A–F
2. docs/10-spec.md §3.3（文件接口）、§4.5（上传流水线顺序）、§8.1（包结构）
3. docs/20-eval-cases.md 的 TC-R09/R10/R11/R12/R13/R14/R15
4. src/test/java/com/sfs/acceptance/FileAcceptanceTest.java（**只读，一条断言都不许改**）
5. .ai/skills/java-secure-file-system.md 红线 1/2/5

允许改动：
- src/main/java/com/sfs/{controller,service,mapper,entity,dto,storage,config}/**
- src/main/resources/mapper/FileMapper.xml（新建）
- src/main/resources/application.yml（存储根、上传上限，如需）
- docs/00-progress.md、docs/30-ai-log.md、CHANGELOG.md

禁止改动：src/test/**、docs/10-spec.md、docs/20-eval-cases.md、docs/00-intent.md、docs/uml/**、db/**、01/02/03

关键约束（由测试断言决定，别自己发明）：
- 存储目录必须是 `<SFS_STORAGE_ROOT>/objects/` —— 测试按这个目录数文件
- 测试注入 `System.setProperty("sfs.storage.root", "target/test-storage")`
- 上传成功 201，响应 JSON 含 `id`
- 10 MB + 1 字节 → **413**（要处理 `MaxUploadSizeExceededException`，别落到 500）
- `.jsp`、`a.pdf.exe`、内容与扩展不符 → **400**，且**不落盘**
- `GET /api/files?page=0` → `{items, total, size:20}`，每页 20、按上传时间倒序、只含本人
- 删除：非所有者 **403**；所有者 204，删后下载 **404**，磁盘对象 −1
- 详情只返回 `{id, originalName, size, mimeType, uploadedAt, owner}`；**不得出现** storageKey / sha256 / nonce / path / absolutePath

执行：
1. `StorageService`：`objects/` 下随机名（≥32 hex）；write/read/delete/exists；路径规范化后必须在根内
2. `ContentTypeDetector`：按文件头魔数识别 8 类白名单（pdf/docx/txt/png/jpg/jpeg/csv/zip）；声明类型与内容不符 → 400
3. `SafeFileName`：拒绝路径分隔符、上跳、绝对路径、空字节；原始名只作元数据
4. `FileService` + `FileMapper`（XML，`#{}` 绑定）+ `File` 实体
5. `FileController`：POST /api/files、GET /api/files、GET /api/files/{id}、GET /api/files/{id}/content、DELETE /api/files/{id}
   —— 替换现有 `FileController` 的空列表占位
6. 按 §2.2-F 把 `anyRequest().permitAll()` 改为默认拒绝 + 白名单（只动 matcher，不动认证判定）
7. 跑测试

验收（全绿才算完）：
- `tools/mvn -q -Dtest=FileAcceptanceTest test` → 6/6 绿
- `tools/mvn -q test` → 26 条中 12 绿 / 14 红 / **0 error**
- 被拒上传后 `objects/` 文件数不变
- 响应体里 storageKey/sha256/nonce/path 0 命中
- 10 MB 整通过、10 MB+1 返回 413

停下找人：
- 改测试、改 10-spec
- 存储根落在 Web 根（resources/static、public）内
- 任何超出 10-spec 的接口形状

收尾：
- 更新台账 §0/§1/§2、追加 ai-log、同步 CHANGELOG
- git commit -m "feat: P4-2 文件（上传/列表/下载/删除）"
- 输出交接块
```
