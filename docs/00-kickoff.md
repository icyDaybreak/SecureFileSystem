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

### 下一张：P3 骨架与架构评审

```markdown
【步骤卡】P3 骨架与架构评审
目标：搭出能启动的空壳，把分层定死，`/health` 返回 200；业务仍是空的（测试继续保持红）。

必读：
1. docs/00-progress.md §0 与 P3 行
2. docs/10-spec.md §1（技术栈/分层）、§3（接口与错误码）、§6（日志白名单）
3. 02-整体工作流程.md 的 P3 节
4. HANDOFF.md §5（坑）——不能 fork 子进程、curl 不可用（用 python urllib 验）

允许改动：
- pom.xml：加 4 个依赖 + spring-boot-maven-plugin
- src/main/java/com/sfs/**（主类、config、HealthController、统一异常处理、空包 package-info）
- src/main/resources/application.yml、application-dev.yml、logback-spring.xml
- docs/00-progress.md、docs/30-ai-log.md、CHANGELOG.md
禁止改动：docs/00-intent.md、docs/10-spec.md、docs/20-eval-cases.md、docs/uml/**、db/**、tools/**、01/02/03 三份 md、根目录 docx/xlsx

依赖（本批批准）：
- spring-boot-starter-security / spring-boot-starter-thymeleaf（版本交 parent 3.5.16）
- org.mybatis.spring.boot:mybatis-spring-boot-starter —— **版本必须现查 Maven Central 再写，禁止凭记忆**；实际版本记进 ai-log
- com.mysql:mysql-connector-j（scope=runtime，版本交 parent）
- maven-surefire-plugin 不动（forkCount=0 保留到 P7）

执行：
1. 加依赖 → `tools/mvn -q -DskipTests compile` 先过，再往下
2. 建包：config / web / service / mapper / entity / security / crypto / storage / audit
3. application.yml：端口 8080；数据源走 ${SPRING_DATASOURCE_*}，口令写成 `${SPRING_DATASOURCE_PASSWORD:}`（P3 允许空值启动，P4 再收紧）
   注意：口令不要出现在会话、文档、日志里；你自己终端里 export 后再启动
4. 统一异常处理：错误页与 JSON 不含堆栈、不含版本号、不含敏感值（错误码照 10-spec §3.2）
5. HealthController：GET /health → 200 `{"status":"UP"}`
6. 架构评审：一句话结论 + 需要改的点（写进台账 §2）

验收（全绿才算完）：
- `tools/mvn -q -DskipTests package` → BUILD SUCCESS，target/ 有带 Main-Class 的可执行 jar
- 启动后 `python -c "import urllib.request;print(urllib.request.urlopen('http://127.0.0.1:8080/health').read())"` → `{"status":"UP"}`
- `tools/mvn -q test` → 仍**失败**（26 红属预期；变成编译错则打回）
- GET /no-such-page → 404，正文无堆栈
- `tools/mvn -q dependency:tree` → mybatis 只有一个版本，无冲突
- 密钥/口令字面量 0 处

停下找人：
- 执行 `db/V1__create_core_tables.sql`（若你还没跑）
- 生成 `SFS_MASTER_KEY`
- 任何超出清单的依赖；任何靠猜的版本号

收尾：
- 更新台账 §0/§1/§2、追加 ai-log、同步 CHANGELOG
- git commit -m "feat: P3 可启动骨架与 /health"
- 输出交接块
```
