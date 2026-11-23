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
4. **装软件 / 动系统由人在自己的终端做**。agent 会话的文件沙箱只允许写工程目录（11-23 实测：`~/.m2`、`C:\dev`、`%LOCALAPPDATA%` 全部 Permission denied，`winget` 在会话里也调不起来）。所以工具链装在工程内 `.tools/`，由用户跑一次脚本；agent 只做工程侧和验收。

---

## 4. 已就绪的开局卡

### P0 环境准备

> **已定**：JDK 用 **Temurin 21 LTS**（11-23）。
> **方案**：工具链装进工程内 `.tools/`（免管理员、免系统污染、可整体删除）；Maven 本地仓库指向工程内 `.m2repo/`（因为 `~/.m2` 在沙箱外写不进）。

#### 第一步：✅ 已完成（11-23 21:00）

```text
JDK   : Temurin 21.0.13.1 LTS   -> .tools\jdk-21
Maven : 3.9.16                  -> .tools\apache-maven-3.9.16
验证  : tools/mvn -v -> Java version 21.0.13.1 (Eclipse Adoptium) / Apache Maven 3.9.16
```

`JAVA_HOME` / `MAVEN_HOME` / `MAVEN_OPTS` 已用 `setx` 写成用户级（新开终端才生效）。
还差一件需要管理员：`Start-Service MySQL96`（管理员 PowerShell 里跑）。

#### 第二步：新开会话，标题 `P0 环境准备`，贴下面这张卡

```markdown
【步骤卡】P0 环境准备（工程侧 + 验收）
目标：工程能构建、能连库、git 仓库就绪。

必读（按顺序）：
1. docs/00-progress.md §0 与 P0 行
2. docs/00-kickoff.md §4（已定的环境方案）
3. 03-开发环境列表.md §2 版本决策 / §4 环境变量 / §5 数据库

允许改动：pom.xml、.gitignore、db/、tools/、docs/00-progress.md、docs/30-ai-log.md
禁止改动：根目录已有 docx/xlsx、.tools/ 内的工具链文件、01/02/03 三份 md

执行：
1. 核对 .tools/jdk-21、.tools/apache-maven-3.9.16 存在；跑 tools/mvn -v
2. 写 .gitignore：target/、.tools/、.m2repo/、storage/、*.log、.env、~$*
3. 写最小 pom.xml：spring-boot-starter-parent 3.5.16 + compiler release 21
   注意：P0 不加 spring-boot-maven-plugin（没有主类会 repackage 失败），P3 再加
4. 写 db/00-init.sql：建库 secure_file_db + 账号 sfs_app【DDL，只生成不执行】
5. git init + 首次提交
6. 跑验收

验收（全绿才算完）：
- tools/mvn -v                      → Java 21.0.x (Eclipse Adoptium) + Maven 3.9.16
- tools/mvn -q -DskipTests package  → BUILD SUCCESS
- mysql -u sfs_app -p -e "select 1" → 返回 1（账号没建就记进"遗留"，不许自己建）
- git status                        → clean

停下找人：
- 执行 DDL（建库建账号）——由用户在管理员 PowerShell / MySQL 客户端里跑
- 生成 SFS_MASTER_KEY
- 启动 MySQL96 服务（需管理员）

收尾：
- 更新 docs/00-progress.md §0、§1 的 P0 行、§2
- 追加 docs/30-ai-log.md
- git commit -m "chore: P0 最小骨架与环境"
- 输出交接块
```
