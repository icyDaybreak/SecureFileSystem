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

### 3.1 三个角色（P4-② 起生效；P4-① 例外，见 3.6）

| 角色 | 谁 | 只负责 | 不负责 |
|---|---|---|---|
| **中台** | 总进度会话 | 发卡、记账、推进阶段、维护台账 | **不做认证/授权类技术判定** |
| **施工** | 子会话 | 实现 + 自测 + 写审计表 + 交复核包 | 不自签、不宣布“通过” |
| **复核** | 单独会话（审计员） | 跑检查、逐项结论、向人提问、**人签字后直接写台账** | 不改业务代码、不改测试、不改 spec |

### 3.2 流转（复核不再经过中台）

```text
中台 --发卡--> 施工 --【复核包】--> 复核 --人签字--> 【复核回执】--> 中台（只记账 + 发下一张）
                   ↑                                        │
                   └──────────── 打回（附断言/红线编号）──────┘
```

- 施工窗口结束时，交接块里必须带**复核包**；用户把它贴进新开的复核会话即可。
- 复核窗口签完，自己写台账 §3 与 `docs/reviews/*`，再给中台一段**复核回执**。
- 中台收到回执只做三件事：改台账状态、发下一张卡、必要时发返工卡。

### 3.3 复核包（施工窗口最后一条必须输出）

```text
【复核包】<编号> <模块>
commit：
审计表：docs/reviews/<...>.md
人必须亲自跑的（1–3 条）：
  1. ...
  2. ...
变更摘要（≤10 行）：
风险自述（自己知道但没解决的）：
```

### 3.4 复核回执（复核窗口最后一条必须输出）

```text
【复核回执】<编号> <模块>
结论：通过 / 打回 / 证据不足
签字人 / 时间：
证据（跑了什么，原样贴关键行）：
遗留（≤5 条，附闭环时点）：
下一步：
```

### 3.5 硬规矩

1. **一个子会话只做一张卡**。做不完写进“遗留”交回，不要顺手多做一步。
2. **验收命令必须真跑**，输出原样贴。跑不过不许说“应该没问题”。
3. **危险动作停下来找人**：认证授权核心逻辑、密钥、DDL/删数据、依赖升级、改测试迁就实现——不许 AI 自己决定（见 02 文档第 4 节）。
4. **需要人工复核的产出，施工直接交复核窗口，不经过中台**；中台不再转发审计内容，也不再代签。
5. **复核窗口的写权限**：只允许 `docs/reviews/**`、`docs/00-progress.md` §3、`docs/30-ai-log.md`；不得改业务代码、测试、`10-spec.md`。
6. **给用户的命令一律用 PowerShell**：`tools/` 下提供 `.ps1` / `.cmd`；确实只能用 bash 的，必须同时给出 PowerShell 等价写法或标注“需要 Git Bash”。
7. **装软件 / 动系统由人在自己的终端做**。agent 会话的沙箱只允许写工程目录（实测 `~/.m2`、`C:\dev`、`%LOCALAPPDATA%` 均 Permission denied，`winget` 调不起来）。工具链装在工程内 `.tools/`，由用户跑脚本；agent 只做工程侧与验收。

### 3.6 P4-① 例外

P4-① 的审计表已建（`docs/reviews/P4-1-认证审计表.md`），继续走“中台 → 用户签字”的旧路径；**从 P4-② 起按 3.2 流转**。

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

### 已完成：P4-① 用户与认证 ✅（11-24，审批 #1 通过）

| 项 | 结果 |
|---|---|
| 认证 | 注册 / 登录 / 锁定 / 退出 / 改密 / 未登录拦截；BCrypt cost 10；`changeSessionId` |
| 会话 | 改密失效该用户全部会话；登出 204；30 分钟空闲超时 |
| 限速 | 5 次锁 5 分钟；未知用户名走同一套 LRU 节奏；401/429 响应逐字节一致 |
| 测试 | Auth 6/6 绿；全量 26 = 6 绿 / 20 红 / 0 error |
| 评审 | AI 预审通过；**认证审批 #1 待你签字**（`docs/reviews/P4-1-认证审计表.md`），未签前 P4-② 不开工 |

---

### 下一张：P4-② 文件管理（**前置：先在审计表上签字**）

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
