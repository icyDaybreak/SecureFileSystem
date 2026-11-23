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

### 已完成：P0 环境准备 ✅（11-23，4/4）

| 项 | 结果 |
|---|---|
| JDK | Temurin 21.0.13.1 → `.tools\jdk-21` |
| Maven | 3.9.16 → `.tools\apache-maven-3.9.16` |
| 构建 | `tools/mvn -q -DskipTests package` BUILD SUCCESS |
| 数据库 | MySQL96 RUNNING；`secure_file_db` + `sfs_app` 已建，`select 1` 通过 |
| git | 已 init，提交 `fb71844` / `636c420` |

遗留（P3/P4 处理）：`SFS_MASTER_KEY` 未生成；MySQL96 启动类型仍 Manual。

### 已完成：P1 意图与需求 ✅（11-23）

| 项 | 结果 |
|---|---|
| 产出 | `docs/00-intent.md`：G1–G3 成功标准、R-01…R-34（P0 30 / P1 4）、NFR-01…08、S-01…S-13、34+13 行追溯矩阵 |
| 复核 | 计数 34/13/8 属实、禁用词 0 命中；**修正 3 处**：MySQL 9.6、NFR-06 措辞、新增 §7.5「404/403 口径」 |
| 提交 | `780d7f0` |

---

### 下一张：P2 规格与评测集

```markdown
【步骤卡】P2 规格与评测集
目标：在写第一行业务代码前，产出"施工图 + 验收清单 + 作业指导书"，并让测试先红。

必读（按顺序）：
1. docs/00-progress.md §0 与 P2 行
2. docs/00-intent.md：§2 需求表、§3 NFR、§4 威胁表、§5 追溯矩阵、§7 边界（**第 5 条 404/403 口径**）
3. 02-整体工作流程.md 的 P2 节（含 skill 文件 6 段模板）
4. 01-报告大纲.md §5.2 / §5.3 / §5.4（报告要引用哪些片段）
5. 03-开发环境列表.md §2.2（技术栈不得擅自更换）
6. HANDOFF.md §5（环境与坑）｜db/README.md（脚本铁律 R1–R5）

允许改动：
- 新建 docs/10-spec.md、docs/20-eval-cases.md、.ai/skills/java-secure-file-system.md
- 新建 src/main/java/com/sfs/SfsApplication.java（≤10 行，仅为让 @SpringBootTest 能启动）
- 新建 src/test/**、src/test/resources/**
- pom.xml：只允许加下面 3 个依赖
- 新建 db/V1__create_core_tables.sql（按 db/README.md 的 R1–R5）
- docs/00-progress.md、docs/30-ai-log.md、CHANGELOG.md

禁止改动：docs/00-intent.md、db/、.tools/、tools/、01/02/03 三份 md、根目录任何 docx/xlsx

依赖清单（03 §2.3 已定版，视为已批准；超出清单必须先问）：
- spring-boot-starter-web
- spring-boot-starter-test（scope=test）
- org.springframework.security:spring-security-test（scope=test）
- 版本一律交给 spring-boot-starter-parent 3.5.16 管理，禁止手写版本号
- security / thymeleaf / mybatis / mysql-connector-j 留到 P3 —— P2 只写规格与 SQL，不写业务代码

执行（严格按顺序，前一步没做完不要跳）：
1. docs/10-spec.md
   a) 4 张表 DDL：users、files、file_permissions、audit_logs
      users 口令列只存 BCrypt；files 存 storage_key + sha256 + size + 原始名；audit_logs 含操作者/动作/资源/时间/结果/来源
   b) 接口表：方法 / 路径 / 入参 / 出参 / 所需权限 / 错误码
      错误码必须落实 00-intent §7.5：非所有者的"无权"与"不存在"同为 403，响应体一致
   c) 加密规则：AES-256-GCM；96 位 nonce + 128 位 tag，每次加密新 nonce；存储格式写死（如 nonce||ciphertext||tag）；密钥来源=SFS_MASTER_KEY 环境变量；SHA-256 校验时机=下载前
   d) 日志字段与脱敏：白名单字段、必须打码的值、禁止出现的值
   e) 附录：R-01…R-34 → 承载它的接口/表字段 映射表（34 行，一条不漏）
   f) NFR-01 的并发模型写成可执行参数（20 会话 = 多少线程、上传/下载/浏览各几路），P5 基准脚本直接照这套数字跑
   g) 由同一份 DDL 产出 `db/V1__create_core_tables.sql`（头部：用途 / 执行命令 / 回滚 SQL）
2. .ai/skills/java-secure-file-system.md
   6 段：目标与范围 / 技术栈（不得更换）/ 安全红线 / 目录规范 / 验收命令 / 反例
   安全红线 6 条照 02 文档 P2，每条配一个"这样写会被拒绝"的代码片段
3. docs/20-eval-cases.md
   TC-R01…TC-R34 + TC-S01…TC-S13（47 条）：编号 / 类型（自动化|手工）/ 前置 / 步骤 / 预期 / 对应需求
   手工类必须写清"输入什么、看什么、怎么判定通过"
4. 测试骨架（要求：能编译、能跑、**结果必须是失败**）
   - src/main/java/com/sfs/SfsApplication.java
   - src/test/java/com/sfs/acceptance/ 下 5 类：AuthAcceptanceTest、FileAcceptanceTest、AclAcceptanceTest、CryptoAcceptanceTest、AuditAcceptanceTest
   - 每类 3–6 个 @Test，用 MockMvc 打 10-spec 定义的接口；现在必然 404/401，这就是预期
   - 只断言 HTTP 行为与磁盘行为，不得断言内部类名/方法名/字段名
5. 自检 + 提交

验收（全绿才算完）：
- `tools/mvn -q test` → **编译成功**，测试实际运行，失败数 = 骨架 @Test 总数（编译错不算通过）
- 10-spec 附录映射表 34 行且无空行
- 20-eval-cases 47 条编号与 00-intent §5 完全对齐
- skill 6 段齐全，红线 6 条各带反例
- 规格里的数字与 00-intent 一致：10 MB / 20 条每页 / 5 次 / 5 分钟 / 30 分钟 / 1000 次
- db/V1__ 与 10-spec 的 DDL 逐字段一致；`docs/uml/03-class.puml` 已按 DDL 对齐（不一致就改图并记一条变更）
- 密钥口令字面量 0 处：`grep -rnE "AES-?256-?KEY|password\s*=\s*[\"']" docs/ src/` 人工确认

停下找人：
- 执行 DDL：默认由你在 MySQL 客户端跑；要我在会话里跑需你明确授权
- 任何超出上述清单的依赖
- 任何形式的密钥生成或写入

收尾：
- 更新 docs/00-progress.md §0、§1 的 P2 行、§2
- 追加 docs/30-ai-log.md
- 同步 CHANGELOG.md 的 Unreleased 段
- git commit -m "docs: P2 规格、评测集与测试骨架"
- 输出交接块
```
