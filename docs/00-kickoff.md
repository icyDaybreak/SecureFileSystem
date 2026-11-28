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
【增加可靠的测试点】
1. <针对本次复核发现的薄弱点，给出可自动化的断言；没有就写“无”>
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
9. **中台不写业务代码、不跑施工验收**：只发卡、校格式、记账、发下一张。中台一旦动手实现，复核就变成自己审自己——2026-11-25 已犯过一次，代码已回滚。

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
| 卡号 | `P<阶段>-<序号或短名>`（如 `P4-7-fix`、`P4-cleanup-A`），且与台账 §1 行一致 |
| 必填键 | 见 3.3 / 3.5，缺一即失败 |
| 结论枚举 | 只能 `通过` / `打回` / `证据不足` |
| 审计表已签 | 回执引用的审计表必须存在，且含 `☑ 通过` 与非空 `签字人：` |
| 授权原话 | `授权：` 非空，且不得是“AI/模型/助手/系统” |
| 签字人 | 不得是 AI / 模型 / 助手 / 系统 |
| 长度 | 变更摘要 ≤10 行；遗留 ≤5 条；增加可靠的测试点 ≤8 条 |
| 证据 | 必须含 `命令原文 → 关键输出行`；只写“全部通过”即退回 |
| 增强测试点 | 回执必须含 `【增加可靠的测试点】`，没有写“无” |

**退回话术**：`退回：缺 <键名>` / `退回：审计表未签字` / `退回：卡号与台账不符`。退回不产生台账变更。

## 4. 开局卡

### 4.1 已完成（按时间顺序）

| 阶段 | 结论 | 关键证据 |
|---|---|---|
| P0 环境 | ✅ 4/4 | `.tools/` 工具链；`mvn package` 通过；`sfs_app` 可连；git 就绪 |
| P1 需求 | ✅ 34/34 可验收 | `docs/00-intent.md`：34 R / 8 NFR / 13 S / 追溯矩阵 |
| P2.5 UML | ✅ 6 张 | `docs/uml/`：用例/部署/类/包-架构/登录时序/下载时序 |
| P2 规格 | ✅ | `10-spec.md`、`20-eval` 47 条、skill 6 段、测试骨架先红 |
| P3 骨架 | ✅ | `/health` 200、可执行 jar、26 红 |
| P4-① 认证 | ✅ 签字（授权代录） | `docs/reviews/P4-1-认证审计表.md` |
| P4-1-fix | ✅ 复核签字 | 29 = 9 绿 / 20 红；`docs/reviews/P4-1-fix-审计表.md` |
| P4-② 文件 | ✅ 复核签字 | 29 = 16 绿 / 13 红 / 0 error；`docs/reviews/P4-2-审计表.md` |
| P4-③ 访问控制 | ✅ 复核签字 | 34 = 27 绿 / 7 红 / 0 error；`docs/reviews/P4-3-审计表.md` |
| P4-④ 文件安全 | ✅ 复核签字 | 34 = 30 绿 / 4 红 / 0 error；`docs/reviews/P4-4-审计表.md` |
| P4-⑤ 审计日志 | ✅ 复核签字 | 36 = 36 绿 / 0 红；`docs/reviews/P4-5-审计表.md` |
| P4-⑥ 管理端启停 | ✅ 复核签字 | 40 = 40 绿 / 0 红；`docs/reviews/P4-6-审计表.md` |
| P4-⑦ 页面层 | ✅ 复核签字 | 49 = 49 绿 / 0 红；Edge 64/64；`docs/reviews/P4-7-审计表.md` |

---

### 4.2 当前：P4-cleanup-A（L1/L2/L5）

#### 施工卡（贴进 `P4-cleanup-A` 会话）

```markdown
【步骤卡】P4-cleanup-A：浏览器超限 413 + 审计 + 换行符
目标：① 浏览器上传 10 MB+1 时走到页面 413，而不是 CSRF 403 JSON；
      ② 页面级 413 写 OVERSIZE 审计；③ 还原 AppErrorController 换行符。
      **不改 CSRF 语义、不改 FileService 的 10 MB 判定。**

必读：
1. P4-⑦-fix 回执的 L1 / L2 / L5
2. docs/10-spec.md §6.3（CSRF）、§6.7（上传）、§3.2（错误体）
3. src/main/resources/application.yml:58-59（当前 10MB/11MB）
4. src/main/java/com/sfs/service/FileService.java:111（应用层 10 MB 判定，已存在）
5. src/main/java/com/sfs/controller/PageController.java 的 uploadTooLarge
6. docs/changes/CR-002-未知路径口径.md（CR 格式）

**返工要求（2026-11-27 复核打回 F1，以本节为准）**：
F1：`12,582,913 B`（12 MB+1）文件 + 浏览器 Accept + 隐藏域 `_csrf` 时仍是 **403 JSON**（CSRF 解析超限），
无 OVERSIZE 审计。根因：guard 阈值 `>13 MB`，而容器 `max-file-size=12MB` —— 12–13 MB 是死区，
请求放行后容器解析失败、CSRF 拿不到 token。
修正：**guard 阈值改为 `Content-Length > 12 MB`（= 容器 max-file-size）**：CL≤12 MB 的请求一定能解析完、
CSRF 能拿到 token，再由业务 10 MB 判定出 413；CL>12 MB 的不解析、直接 413 页面 + OVERSIZE 审计。
无 Content-Length 的 multipart（chunked）：明确拒绝（413 + OVERSIZE，CR 写明理由），不得放行到解析。
容器 12/13 MB、业务 10 MB、CSRF 语义均不变。新增用例 `12,582,913 B` 浏览器隐藏域；全量 **60/60 绿**。

**设计（方案1的正确形态，已定，别再改）**：
纯 Content-Length 的 guard 抓不到“10 MB+1”——multipart 有边界/头开销，文件大小无法由长度精确反推。
所以：**把容器上限抬到 12 MB / 13 MB，让 multipart 解析能完成**，CSRF 能读到 token，
再由应用层已有的 10 MB 判定返回 413；guard 兜“解析不了”的请求：**CL > 容器上限（12 MB）→ 直接 413**
（原写 >13 MB 是错的，见返工要求）。

允许改动：
- 新建 docs/changes/CR-003-CSRF先手超限.md
- docs/10-spec.md：仅 §6.7 上传上限与 413 审计一行、以及 §6.3 备注
- docs/20-eval-cases.md：仅 TC-R09 备注（页面 413 路径）
- src/main/resources/application.yml（max-file-size: 12MB、max-request-size: 13MB，注释写明业务上限仍是 10 MB）
- 新建 src/main/java/com/sfs/security/UploadSizeGuardFilter.java
- src/main/java/com/sfs/config/SecurityConfig.java（仅 addFilterBefore(guard, CsrfFilter.class)）
- src/main/java/com/sfs/controller/PageController.java（uploadTooLarge 写 OVERSIZE 审计）
- src/main/java/com/sfs/controller/AppErrorController.java（**仅还原 CRLF，不改逻辑**）
- src/test/**（只许新增）
- docs/00-progress.md、docs/30-ai-log.md、CHANGELOG.md、docs/reviews/P4-cleanup-A-审计表.md（空表）
禁止改动：CSRF 开关/语义、FileService.MAX_FILE_SIZE、ContentTypeDetector、db/**、pom.xml、现有测试断言

执行：
1. CR-003：记录“容器上限 10→12 / 11→13、业务上限仍 10、guard 兜 CL > 容器上限(12 MB)”的决策与理由；补 2026-11-27 返工更正（原 >13 MB 造成 12–13 MB 死区）
2. application.yml 改 12MB/13MB；注释：`容器上限仅用于让 CSRF 读取 token，业务判定见 FileService`
3. UploadSizeGuardFilter：`Content-Type: multipart/form-data` 且 `Content-Length > 12 MB` → 413；无 Content-Length 的 multipart → 同样 413 + OVERSIZE；
   按 Accept 返回 HTML/JSON；已登录才拦（匿名交给安全链，保持 401/302）；写 `FILE_UPLOAD/DENIED/OVERSIZE`
4. SecurityConfig：`addFilterBefore(new UploadSizeGuardFilter(...), CsrfFilter.class)`
5. PageController.uploadTooLarge：补 `FILE_UPLOAD / DENIED / OVERSIZE` 审计，页面文案不变
6. AppErrorController：换行符还原为 CRLF（L5），`git diff --ignore-space-at-eol` 只剩功能差异
7. 测试新增 4 条：
   - 浏览器式 Accept + 隐藏域 `_csrf` 上传 10 MB+1 → **413 HTML** + 页面含“文件超过 10 MB 限制” + 审计 OVERSIZE
   - **浏览器式 Accept + 隐藏域 `_csrf` 上传 `12,582,913 B`（12 MB+1）→ 413 HTML + OVERSIZE（F1 回归）**；**必须在真实容器（起 jar + curl）跑**，MockMvc 不触发容器上限、不算证据
   - 14 MB 上传（浏览器式）→ 413 HTML，且未进入解析（guard 生效）
   - API（`Accept: */*`）10 MB+1 → **413 JSON 原样不变**
8. 跑测试

验收（全绿才算完）：
- 全量 56 + 4 = **60 绿 / 0 error**
- 浏览器路径不再出现 CSRF 403 JSON（测试 + 手动均可证）
- 413 的 OVERSIZE 审计行存在（actor/资源/结果）
- `src/main` diff 只含上述文件；AppErrorController 的 diff（ignore eol）仅功能行
- 无 db/pom 改动
- F1 证据来自真实容器 HTTP + 库行；MockMvc 只作辅证

停下找人：要关 CSRF 或改其语义；要动 FileService 的 10 MB 上限；任何 DDL

收尾：
- 更新台账 §0/§1/§2、ai-log、CHANGELOG
- git commit -m "fix: P4-cleanup-A 浏览器超限 413 与审计"
- 输出【复核包】（审计表路径 docs/reviews/P4-cleanup-A-审计表.md）
```

#### 复核卡（同批下发）

```text
【复核卡】P4-cleanup-A（2026-11-27 打回后的返工复核）
卡号：P4-cleanup-A
说明：本轮只复核返工后的新 commit；F1 必须闭环。上一轮结论见 docs/reviews/P4-cleanup-A-复核.md，不得改写。
配套输入：下方原样贴施工的【复核包】
被复核：<施工给出的 commit>
审计表：docs/reviews/P4-cleanup-A-审计表.md
必跑命令（与施工卡验收段一致）：
- .\tools\mvn.cmd -q test → **60 绿 / 0 error**
- 浏览器式上传 10MB+1 → 413 HTML；**12,582,913 B → 413 HTML（F1）**；API 请求 → 413 JSON
- 查库/日志：存在 FILE_UPLOAD/DENIED/OVERSIZE 行
特别复核项：
- **CSRF 没被削弱**：无 token 的表单仍是 403；CR-003 里能看到为什么抬上限不等于放宽校验
- **业务上限仍是 10 MB**：FileService 判定未被改
- **L5 真的只是换行符**：ignore-eol diff 只剩功能行
- **F1 闭环**：12,582,913 B + 浏览器 Accept + 隐藏域 `_csrf` → 413 HTML、无 FORBIDDEN JSON、恰好一条 `FILE_UPLOAD/DENIED/OVERSIZE`、无对象落盘；同请求 header token 的行为与隐藏域一致
- **无死区**：guard 阈值必须 = 容器 max-file-size（12 MB）；核对 CR-003 已写更正
交付物（缺一不可）：
1) 复核文档：逐项 ✅/❌/⚠️ + 证据 + 遗留，签字栏留空
2) 技术结论：建议通过 / 建议打回 / 证据不足
3) 【增加可靠的测试点】≤8 条
禁止：代签、直接写“通过”、把“用户授权”当成已签、只出回执不出文档
流程：出文档 → 等人确认 → 才生成【复核回执】（授权：逐字引用人的原话）
```

---

### 4.3 下一张：P4-cleanup-B（测试补强，test-only）

#### 施工卡（贴进 `P4-cleanup-B` 会话）

```markdown
【步骤卡】P4-cleanup-B：测试补强（test-only）
目标：把两份回执里的增强测试点全部落地；**产品代码 0 改动**；全量从 **60** 涨到 **≥79** 且全绿。

必读：
1. P4-⑦-fix 回执的【增加可靠的测试点】8 条
2. P4-④ 回执的【增加可靠的测试点】8 条
3. P4-⑦-fix 回执 L4（409 HTML 未单独构造）
4. 各审计表的 §7/§8（已有测试点编号）
5. P4-cleanup-A 返工回执的 L2（uploadTooLarge 直测）、L3（MockMvc 不是权威）、L8（匿名矩阵）

允许改动：
- src/test/**（只许新增文件；现有断言 0 改动）
- tools/**（只新增探测脚本）
- docs/00-progress.md、docs/30-ai-log.md、CHANGELOG.md、docs/reviews/P4-cleanup-B-审计表.md（空表）
禁止改动：src/main/**、db/**、pom.xml、10-spec、20-eval、intent、uml、现有测试断言

执行（编号即测试名前缀，便于复核对照）：
B-01 单源一致性：files.html 提示 / accept / ContentTypeDetector / FileService.MAX_FILE_SIZE / application.yml 四者相等
B-02 10 MB 边界 + 真实表单形状（隐藏域 _csrf，超限）
B-03 页面 413 可达性与 OVERSIZE 审计
B-04 Accept 矩阵：403/404/409/413 × {浏览器式, */*, application/json}
B-05 401 矩阵：匿名页面/API，浏览器式 → 302；JSON → 401；另补匿名 × {无 token, 10MB+1, 12MB+1} 仅断言“被拒绝且无对象”（A 回执 L8）
B-06 错误页无泄漏：注入 <script>/路径/SQL/异常类名/超长 reason → 只渲染白名单句子
B-07 页面/API 文案同源：/files/{otherId} 403 与 /api 403 同一句
B-08 范围守卫：断言关键文件 diff 为空（脚本形式，可放 tools/）
C-01 密文/DB nonce 绑定（对象前 12B = files.nonce；长度 = 明文 + 28）
C-02 分位置篡改：nonce / 中段 / tag 各 1 字节 → 409
C-03 摘要/长度分支：改 files.sha256 / size_bytes → 409
C-04 缺对象：删对象后下载 → 500 固定体、无路径
C-05 密钥矩阵：缺失/空白/非法 Base64/31B/33B → 启动失败，固定消息 1 次
C-06 真实 10 MB 边界（RANDOM_PORT）
C-07 脱敏回归：上传/下载/篡改/缺对象日志与响应 0 命中
C-08 nonce 唯一性 1000 次
B-09 409 HTML 成对断言（L4）：篡改密文后浏览器式 → 409 HTML；API → 409 JSON
B-10 `uploadTooLarge` 纵深直测（A 回执 L2）：直接触发 `MaxUploadSizeExceededException` → 413 HTML + 恰好 1 条 OVERSIZE（guard 已拒时不得双写）
B-11 变异敏感（A 回执 L2）：`tools/` 脚本把 guard 阈值临时改 13 MB → 12,582,913 B 用例**必须红**；脚本还原后 `git diff` 为 0

不能自动化的（如真机 Chrome）不硬测：在审计表写“未覆盖 + 原因”，不要写“已验证”。

验收（全绿才算完）：
- 新增 **≥19 条**，全量 **≥79 绿 / 0 error**（基线 60）
- `git diff --stat` 中 src/main 为 0
- 每条测试名以 B-xx / C-xx 开头，复核时可逐条对照
- 审计表有一张“测试点 → 测试名 → 结果”的映射表（19 行）

停下找人：发现必须改产品代码才能测（那是缺陷，登记，不硬测）；任何 DDL/新依赖

收尾：
- 更新台账 §0/§1/§2、ai-log、CHANGELOG
- git commit -m "test: P4-cleanup-B 增强测试点全量落地"
- 输出【复核包】（审计表路径 docs/reviews/P4-cleanup-B-审计表.md）
```

#### 复核卡（同批下发）

```text
【复核卡】P4-cleanup-B
卡号：P4-cleanup-B
配套输入：下方原样贴施工的【复核包】
被复核：<施工给出的 commit>
审计表：docs/reviews/P4-cleanup-B-审计表.md
必跑命令（与施工卡验收段一致）：
- .\tools\mvn.cmd -q test → **≥79 绿 / 0 error**（基线 60）
- 抽查 3 条（B-04 / C-02 / C-05）亲自看断言是否真的断言了
特别复核项：
- **产品代码 0 改动**：`git diff <base> -- src/main` 为空
- **没有“假测”**：断言不能只判断状态码，必须断言正文/头/磁盘/审计行
- **映射表完整**：19 个编号一个不漏
交付物（缺一不可）：
1) 复核文档：逐项 ✅/❌/⚠️ + 证据 + 遗留，签字栏留空
2) 技术结论：建议通过 / 建议打回 / 证据不足
3) 【增加可靠的测试点】≤8 条
禁止：代签、直接写“通过”、把“用户授权”当成已签、只出回执不出文档
流程：出文档 → 等人确认 → 才生成【复核回执】（授权：逐字引用人的原话）
```

---

### 4.4 下一张：P4-cleanup-C（部署态验证，3 门，截止 2026-12-04 18:00）

> 来源：P4-cleanup-B 复核回执 §四 的三个“未关闭”节点。**C 未签字不得进 P5。**

#### 施工卡（贴进 `P4-cleanup-C` 会话）

```markdown
【步骤卡】P4-cleanup-C：部署态验证（关闭 B 回执 §四 的 3 个修复节点）
目标：把三个“未关闭”节点变成有证据的“已验证”——C-1 部署脚本+非法 key 的日志行为、
C-2 真实浏览器 DOM、C-3 宿主机滚动日志脱敏。**产品代码 0 改动**。
截止 **2026-12-04 18:00**；做不到的写“未覆盖 + 原因”，不得写“已验证”。

环境事实（如实写，禁止伪称）：
- 本机**无 Docker**（`docker` 不存在）→ 用**部署脚本 + 独立 JVM 进程**代替“容器层”，报告里写明这是部署脚本层，不是容器。
- **无 Chrome**（用户 2026-11-26 决定暂缓）；有 Edge → C-2 用 **Edge + Playwright（channel=msedge）**；
  Playwright 不可用则退 **Selenium + Edge WebDriver**；两者都不行才登记“未覆盖”，不得用 curl 冒充浏览器。

必读：
1. docs/reviews/P4-cleanup-B-复核.md §四/§五（三个节点的原文与验收证据）
2. tools/run-dev.cmd、tools/run-dev.ps1（启动、日志参数）
3. docs/10-spec.md §6.4/§6.7（错误页与上传上限）
4. P4-cleanup-B 回执（target/P4-cleanup-B-复核回执.txt）

允许改动：tools/**（只新增部署验证脚本）、src/test/**（仅新增）、docs/**、logs/（gitignored）
禁止改动：src/main/**、db/**、pom.xml、10-spec/20-eval/intent/uml、现有测试断言

执行：
C-1 部署脚本 + 5 类非法 key（缺失 / 空白 / 非 Base64 / 31B / 33B）→ 独立进程启动：
    exit 1、冻结消息**恰好 1 次**、日志文件内 key 值 0 命中、无堆栈/路径泄漏；
    证据：命令、退出码、日志文件路径与命中行号
C-2 浏览器 DOM：起应用 → Edge(headless) + bob 会话打开 GET /files/{aliceId}：
    `document.body.innerText` 含冻结 403 句；无 `"code"`/`storageKey`/对象路径；截图 + 页面源码 + 日志
C-3 宿主机滚动日志：`logging.file.name=logs/sfs.log` + size 轮转（1MB×3）：
    上传/下载/篡改后 grep `storageKey|marker|SFS_MASTER_KEY|口令` → 0 命中；证据：命令 + 行数 + 轮转文件列表

验收（全绿才算完）：
- 三份证据写入 docs/reviews/P4-cleanup-C-审计表.md（命令 / 输出 / 截图片名 / 日志路径）
- 全量仍 **82/82 绿**（0 产品代码改动）
- 每条“已验证”都附可复现命令；Docker/Chrome 未使用就明确写“未覆盖”
- 收尾：更新台账 §0/§1/§2、ai-log、CHANGELOG；commit "test: P4-cleanup-C 部署态验证三关"；输出复核包
```

#### 复核卡（同批下发）

```text
【复核卡】P4-cleanup-C
卡号：P4-cleanup-C
配套输入：下方原样贴施工的【复核包】
被复核：<施工给出的 commit>
审计表：docs/reviews/P4-cleanup-C-审计表.md
必跑命令：
- .\tools\mvn.cmd -q test → 82 绿 / 0 error
- 自己复跑 C-1 / C-2 / C-3 各一次（不许只读施工日志）
特别复核项：
- **C-1 是真独立进程**：不是 mvn test 内 fork；证据要有 exit code 与日志行号
- **C-2 是真 DOM**：innerText 原文 + 截图；curl 的 HTML 正文不算浏览器证据
- **C-3 是真日志文件**：给出路径、轮转后的文件、grep 命中 0
- **无伪称**：没 Docker 就不能出现“容器已验证”；没 Chrome 就不能出现“Chrome 已验证”
- **产品代码 0 改动**：git diff <base> -- src/main 为空
交付物（缺一不可）：
1) 复核文档：逐项 ✅/❌/⚠️ + 证据 + 遗留，签字栏留空
2) 技术结论：建议通过 / 建议打回 / 证据不足
3) 【增加可靠的测试点】≤8 条
禁止：代签、直接写“通过”、把“用户授权”当成已签、只出回执不出文档
流程：出文档 → 等人确认 → 才生成【复核回执】（授权：逐字引用人的原话）
```

---

### 4.5 下一张：P5 安全渗透与性能基线（C 已于 2026-11-27 签字，可直接开）

#### 施工卡（贴进 `P5 渗透` 会话）

```markdown
【步骤卡】P5 安全渗透与性能基线
目标：S-01…S-13 每条都有"做法 + 结果 + 证据"；NFR-01/02 有实测数据；8 条加密测试点落地；
      全量测试全绿（当前 82，允许新增）。

必读：
1. docs/00-progress.md §2.3（加密 8 条）、§2.4（累积待办）
2. docs/20-eval-cases.md 的 TC-S01…TC-S13、TC-R33/R34
3. docs/10-spec.md §7（NFR-01 20 会话 = 5 上传 + 5 下载 + 10 浏览 / 600s；NFR-02 p95）
4. 02-整体工作流程.md 的 P5 渗透清单
5. 现有 docs/reviews/P4-*-审计表.md（里面有可复用的手工命令）

允许改动：
- 新建 docs/evidence/**（每案一个 .md + 原始输出/截图说明）
- src/test/**（**只许新增**：并发、篡改矩阵、密钥矩阵、失败矩阵）
- tools/**（只新增探测脚本）
- `src/main/resources/logback-spring.xml`（**仅限 P5-0 的 C-fix**，一次性，改完即冻结，不得顺带改别的配置）
- docs/00-progress.md、docs/30-ai-log.md、CHANGELOG.md、docs/reviews/P5-审计表.md（空表）
禁止改动：其余业务代码（发现缺陷先登记，交中台开 fix 卡）、db/**、pom.xml、10-spec、20-eval、intent、uml、现有测试断言、db/**、pom.xml、10-spec、20-eval、intent、uml、现有测试断言

执行：
0. **P5-0（开工第一个小时，做完再进主体）**：
   a. **C-fix**：修产品默认 `logback-spring.xml` 的启动失败脱敏——5 类非法 `SFS_MASTER_KEY`
      （缺失/空白/非 Base64/31B/33B）→ exit 1、冻结消息恰好 1 次、`\tat ` 0 行、盘符与 `jar:nested` 0 命中、key 原文 0 命中；
      验收口径与证据格式照 `docs/reviews/P4-cleanup-C-fix-审计表.md`；**不单开三轮复核**，随 P5 回执一起交。
   b. **F-5**：按 A5 清理共享库测试数据（824 files / 922 users，硬点 2026-11-28 18:00）。
   c. F-6（P4-⑦ §8 的 8 条测试点）未做就一并补，做过了在回执里写“已完成+证据”。
1. 逐条跑 S-01…S-13：按 20-eval 的输入与判据，每条写 docs/evidence/S-xx.md：
   攻击做法（命令原文）→ 实际响应 → 是否泄露 → 结论
2. 性能：NFR-01 20 并发 10 分钟（5 上传 + 5 下载 + 10 浏览），记录 5xx 数、失败率；
   NFR-02 取登录/列表/10MB 下载 p95
3. 8 条加密测试点：能自动化的写成 JUnit，不能的写探测脚本（放 tools/）
4. 发现缺陷：登记 docs/evidence/defects.md（编号/复现/影响/建议），**不改业务代码**
4b. 审计写失败注入（P4-⑥ 回执 L6）：让 AuditWriter 抛异常，确认 fail-open 取舍与提交顺序，结果入 evidence
5. 汇总：S 表 13 行 + 性能表 + 缺陷表

验收（全绿才算完）：
- 13 条 S 全有 evidence 文件，无“未测”
- NFR-01：5xx = 0、失败率 ≤ 1%；NFR-02 达标（不达标必须在审计表写原因与数字）
- 全量测试全绿（当前 89，允许新增）
- 缺陷全部登记（0 条也要写“无”）

停下找人：改业务代码、DDL、新依赖、任何“为了过测试”的改动

收尾：
- 更新台账 §0/§1/§2、ai-log、CHANGELOG
- git commit -m "test: P5 渗透与性能基线"
- 输出【复核包】（审计表路径 docs/reviews/P5-审计表.md）
```

#### 复核卡（同批下发；与复核包一起贴进复核窗口）

```text
【复核卡】P5 安全渗透与性能基线
卡号：P5
配套输入：下方原样贴施工的【复核包】
被复核：<施工给出的 commit>
审计表：docs/reviews/P5-审计表.md
必跑命令（与施工卡验收段一致）：
- .\tools\mvn.cmd -q test → 全量绿（当前 89，允许新增）/ 0 error
- 抽查 3 条 evidence：按文件里的命令亲自复现一次
- 性能：复跑一次 20 并发（至少 60s 短跑）确认量级一致
特别复核项：
- **攻击真的做了**：evidence 里要有请求/响应原文或截图，不允许只写“已测试，通过”
- **失败也要留痕**：403/409/413 等拒绝路径的审计记录
- **数字对得上**：性能表与审计行数、测试通过数互相印证
交付物（缺一不可）：
1) 复核文档：逐项 ✅/❌/⚠️ + 证据 + 遗留，签字栏留空
2) 技术结论：建议通过 / 建议打回 / 证据不足
3) 【增加可靠的测试点】≤8 条
禁止：代签、直接写“通过”、把“用户授权”当成已签、只出回执不出文档
流程：出文档 → 等人确认 → 才生成【复核回执】（授权：逐字引用人的原话）
```

### 4.6 已完成：P6 度量与达成分析（2026-11-28 签字，授权代录）

> P5 于 2026-11-28 签字（授权代录，回执 `docs/reviews/P5-复核回执.md`）。**D-01 不再单开三轮修复卡**，作为 P6-0 在首小时修完，随 P6 回执一次性验收。

#### 施工卡（贴进 `P6 度量` 会话）

```markdown
【步骤卡】P6 度量与达成分析（含 P6-0 缺陷修复）
目标：把“做得怎么样”变成数字——需求覆盖率、用例通过率、缺陷数与修复情况、AI 返工次数、
签名次数；逐行回填报告 8.5；8.6 素材齐；并在首小时关掉 P5 遗留的 D-01。

必读：
1. docs/evidence/defects.md（D-01 机制与建议修法）
2. docs/reviews/P5-审计表.md、docs/reviews/P5-复核回执.md（89/89、NFR 数据、遗留）
3. docs/00-intent.md（34 R + 8 NFR + 13 S + 追溯矩阵）
4. 02-整体工作流程.md §P6（度量口径）与 01-报告大纲.md 的 8.5/8.6/6.7
5. src/main/java/com/sfs/service/AuthService.java、audit/AuditService.java（fail-open 包装在哪）

允许改动：src/main/java/com/sfs/service/AuthService.java（**仅**审计调用改走已有 fail-open 路径，
不得改认证判定逻辑）、src/test/**（新增回归）、docs/**、tools/**（只新增统计脚本）
禁止改动：db/**、pom.xml、10-spec/20-eval/intent/uml 的既有条目、其他业务代码、现有测试断言

执行：
0. **P6-0：修 D-01**（约 30 分钟）
   - 让 AuthService 的登录/失败/锁定/改密审计走 AuditService（或等价 try/catch RuntimeException）；
     审计写失败时：合法登录仍 200 + 一条 `audit write failed` 告警日志，**不得 500**
   - 新增回归：注入 AuditWriter 抛 IllegalStateException → 正确口令登录 200；错误口令仍 401/429
   - 顺手把 `AuditAuthFailClosedTest` 从“特征化缺陷”改为“D-01 已修”的正向断言（命名保留）
   - 验收：全量 90 绿（89+1）、该用例前后行为对调、`src/main` 仅 AuthService 一处改动
1. 度量：需求覆盖率（34 R / 8 NFR / 13 S 逐条有无证据）、用例通过率、测试总数演进
   （26→29→34→36→40→49→56→60→82→89→90）、缺陷数（D-01、O-01…O-03、A7/B2/A6）、
   返工次数（A 打回 1 次、B 返工 1 次、C 自签 1 次、卡面计数错 2 次）、人工签字次数
2. 回填报告 8.5 达成度表：每条“达成 / 部分达成 / 未达成 + 原因”，**一个不漏**
3. 8.6 缺陷与教训：D-01 的“fail-open 只包了一半”、C-fix 的“验证用了部署层配置”、
   B 的“MockMvc 假绿”、A 的“卡面 59→60 计数错”
4. 产出 `docs/evidence/P6-metrics.md`（数字 + 口径 + 得出方式，可复算）

验收：
- 全量 90/90 绿、0 error；D-01 回归用例先红（改造前）后绿
- P6-metrics.md 每个数字都注口径与来源文件；未达成项有原因
- 收尾：台账 §0/§1/§2.4/§4/§5、ai-log、CHANGELOG；commit；输出复核包
```

#### 复核卡（同批下发）

```text
【复核卡】P6
卡号：P6
配套输入：下方原样贴施工的【复核包】
被复核：<施工给出的 commit>
审计表：docs/reviews/P6-审计表.md
必跑命令：
- .\tools\mvn.cmd -q test → 90 绿 / 0 error
- 亲自跑 D-01 回归：AuditWriter 抛异常 → 登录 200 + 告警；错误口令仍 401/429
特别复核项：
- **D-01 真修**：不是把测试改绿，而是 AuthService 的审计调用路径变了；`git diff` 只看该文件
- **认证判定未被削弱**：口令错、锁定、改密踢会话的既有用例全绿
- **度量可复算**：抽查 3 个数字，从仓库文件能重算出来
- **8.5 无漏行**：34 R / 8 NFR / 13 S 每条都有结论
交付物（缺一不可）：
1) 复核文档：逐项 ✅/❌/⚠️ + 证据 + 遗留，签字栏留空
2) 技术结论：建议通过 / 建议打回 / 证据不足
3) 【增加可靠的测试点】≤8 条
禁止：代签、直接写“通过”、把“用户授权”当成已签、只出回执不出文档
流程：出文档 → 等人确认 → 才生成【复核回执】（授权：逐字引用人的原话）
```

---

### 4.7 下一张：P7 文档与打包（P6 已签；含 A6 迁出与 L1 补测）

> P6 于 **2026-11-28 签字**（授权代录，`docs/reviews/P6-审计表.md` §十）。P7 不改产品逻辑：只做交付物 +
> 两件"到别人机器上会被放大"的收尾（A6 `forkCount=0` 迁出 pom、P6 遗留 L1 两条 fail-open 注入用例）。
> 报告数字一律来自 `docs/evidence/P6-*.md`，**不得重算口径、不得改动已达成的判定**。

#### 施工卡（贴进 `P7 文档打包` 会话）

```markdown
【步骤卡】P7 文档与打包
目标：交付三件套（综合报告、PPT、README + 压缩包），并完成两项交付前收尾：
A6 把 `forkCount=0` 从 pom 迁到 profile、补 L1 两条 fail-open 注入用例。

必读：
1. 01-报告大纲.md（章节/字数）、02-整体工作流程.md §P7（交付清单）
2. docs/evidence/P6-achievement-table.md（8.5 的 55 行）、P6-defects-and-lessons.md（8.6 四例）、
   P6-metrics.md（6.7 指标与 §五/§六）
3. docs/ui-design.md、docs/uml/out/*.png（插图）、docs/10-spec.md、docs/00-intent.md
4. docs/00-progress.md §3（已知缺口）与 §4（结转项）
5. pom.xml（surefire）、tools/mvn.cmd、tools/run-dev.cmd、tools/demo-tour.cmd

允许改动：
- pom.xml（**仅** surefire `forkCount` 迁入 `<profiles><profile><id>sandbox</id>`）
- tools/mvn.cmd / tools/mvn（**仅**默认激活 `-Psandbox`）
- src/test/**（**仅**新增 L1 两条）
- docs/**（新增 `docs/report/`、`README.md`）
- `dist/`（新增：打包脚本、清单、zip）
禁止改动：src/main/**、db/**、10-spec/20-eval/intent/uml 的既有条目、现有测试断言、删任何测试、
已签字的审计表与证据文档改数字

执行：
0. **P7-0 A6 迁出**（约 30 分钟）
   - pom 默认（无 profile）恢复 Maven 常规 fork；沙箱行为由 `-Psandbox` 提供
   - `tools/mvn.cmd`、`tools/mvn` 默认带 `-Psandbox`，保证本机与现在完全一致
   - 验收：`tools\mvn.cmd -q test` → **90 绿**；`mvn -q test`（不带 profile，需先 `source target/test-env.sh`
     或设置环境变量）→ 同样绿；两条命令都能跑通说明迁出真实
1. **P7-0 L1 补测**（2 条，test-only）
   - 注入抛 `IllegalStateException` 的 `AuditWriter`，分别走 **logout** 与 **改密**：
     断言响应仍 200/302、会话按原语义失效、日志含 `audit write failed`、库内无半截行
   - 验收：全量 **92 绿**（90+2）；两条先红后绿，红日志留 `target/`
2. **README（NFR-07）**：从"干净机器"视角写：装 JDK 21/Maven → 建库执行 `db/00-init.sql` →
   设 `SFS_MASTER_KEY`、`SPRING_DATASOURCE_PASSWORD`、`SFS_BOOTSTRAP_ADMIN_USERNAME/PASSWORD` →
   `tools\run-dev.cmd` → 打开 8080 登录；附常见错误（缺 key 启动失败/端口占用/库表缺失）与
   `tools\mvn.cmd -q test` 说明；**末尾写实测耗时**（NFR-07："新机 1 小时内跑起来"）
3. **报告正文**：按 01 大纲逐章落 `docs/report/报告.md`
   - 8.5 直接粘 `P6-achievement-table.md` 的 55 行（不重排、不改判定）
   - 8.6 用 `P6-defects-and-lessons.md` 四例；6.7 用 `P6-metrics.md` 数字
   - 第 9 节写边界：A7 单实例、B1 非 ASCII 下载头、NFR-03 未造数、Chrome 暂缓、L4 真机点击
   - 插图取 `docs/uml/out/*.png`；引用代码写相对路径 + 行号；**不写"全部达成"**
4. **PPT**：10–14 页：问题 → 架构 → 安全机制（认证/加密/审计/越权） → 度量与数据 → 演示步骤 → 不足与边界；
   数字与报告一致；插入 2–3 张 UML/界面截图
5. **打包**：`dist/<学号>_<姓名>.zip`（信息未提供前用 `学号_姓名.zip` 占位并在清单注明），
   含 `src/`、`pom.xml`、`db/`、`README.md`、`docs/report/`、PPT、`docs/uml/out/`；
   **不含** `target/`、`.git/`、`logs/`、`storage/`、`.tools/`、`.m2repo/`、`dist/` 自身；
   生成 `dist/清单.txt`（文件数 + 逐文件 sha256 + 生成命令）

验收：
- 全量 **92/92 绿、0 error、0 skipped**；`git diff -- src/main db` 为 0
- README 按步骤可在干净目录走到登录页，耗时记录 ≤ 60 分钟
- 报告 8.5 = 55 行且与 `P6-achievement-table.md` 逐字一致；8.6 = 四例；6.7 与 `P6-metrics.md` 一致
- zip 解压到另一目录后不改文件即可 `tools\run-dev.cmd` 起服务（实测一次）
- 收尾：台账 §0/§1/§4/§5、ai-log、CHANGELOG（0.9.0 → 1.0.0-rc）、commit、输出复核包
```

#### 复核卡（同批下发）

```text
【复核卡】P7
卡号：P7
配套输入：下方原样贴施工的【复核包】
被复核：<施工给出的 commit>
审计表：docs/reviews/P7-审计表.md
必跑命令：
- .\tools\mvn.cmd -q test → 92 绿 / 0 error
- 不带 -Psandbox 再跑一次 → 同样 92 绿（证明 A6 真迁出，不是只改了包装脚本）
特别复核项：
- **报告数字不漂**：抽查 5 处（8.5 行数 55、达成 43/55、NFR-01 请求数、测试 90→92、缺陷 1/1）与 evidence 文件比对
- **README 可复现**：按 README 在干净目录走到登录页（至少到 8080 200），核对环境变量名与错误提示
- **A6 真迁出**：`git diff pom.xml` 中 forkCount 只在 profile 内；默认构建不依赖 profile
- **L1 是真注入**：注入抛异常的 AuditWriter，而非改断言/改产品代码
- **zip 无污染物**：解压后无 target/.git/logs/storage/.tools，文件数与清单一致
交付物（缺一不可）：
1) 复核文档：逐项 ✅/❌/⚠️ + 证据 + 遗留，签字栏留空
2) 技术结论：建议通过 / 建议打回 / 证据不足
3) 【增加可靠的测试点】≤8 条
禁止：代签、直接写"通过"、把"用户授权"当成已签、只出回执不出文档、改产品代码、改已签字证据里的数字
流程：出文档 → 等人确认 → 才生成【复核回执】（授权：逐字引用人的原话）
```

---

### 4.8 归档

- 历史施工卡、复核卡（P4-1-fix、P4-② 等）全文在 git 历史：`git log -p docs/00-kickoff.md`
- 对应审计表：`docs/reviews/` 下按卡号命名
