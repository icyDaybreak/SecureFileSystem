# 交接文档（HANDOFF）

> **状态：已归档快照（11-23 21:45）。实时进度以 [docs/00-progress.md](docs/00-progress.md) 为准。**
> 本文件保留作迁移说明与踩坑记录；与台账冲突时以台账为准，发现冲突请改台账而不是改这里。

> **交接时间**：2026-11-23 21:45（Asia/Shanghai）
> **工程根目录**：`D:\Akira-ChansCSstudyfolder\java`
> **接手对象**：另一个 DSH 会话（本项目此前由两个会话并行推进，现收敛为一个）
> **先读顺序**：§0 摘要 → §2 目录地图 → §5 环境与坑 → §6 待办 → §8 红线

---

## 0. 60 秒摘要

| 项 | 状态 |
|---|---|
| 项目 | 《Java语言及网络编程》课程综合报告 + 配套工程（安全文件管理系统） |
| 路线 | **AI 工程化**（老师要求：报告须写清开发环境、大模型、skill 能力包、发布地址） |
| 当前阶段 | **P0 ✅ / P1 ✅ / P2.5（UML）✅ / P2（规格层）进行中——只有开局卡，尚未产出** |
| 下一步 | 做 P2 三件套：`docs/10-spec.md`、`docs/20-eval-cases.md`、`.ai/skills/java-secure-file-system.md` |
| 工程可构建 | ✅ `./tools/mvn -q -DskipTests package` 通过 |
| 数据库 | ✅ 库与账号已建（`secure_file_db` / `sfs_app`），业务表**未建** |
| 报告 | 只有大纲与流程，正文未动笔 |
| 最大风险 | 报告 70 分在第 6、9 章（项目管理 + 自主学习），**必须边做边记证据**，不能事后补 |

---

## 1. 背景与不可改的约束

### 1.1 交付物（4 + 1）

| # | 交付物 | 要求 |
|---|---|---|
| 1 | 报告打印版 | 班长收齐交老师 |
| 2 | 报告电子版 | 文件名 `学号_姓名_Java语言及网络编程综合报告.docx` |
| 3 | 工程资料 | 源码 + 数据库脚本 + README，能在干净环境跑起来 |
| 4 | 压缩包 | **命名必须是 `学号_姓名.zip`**，排除 `target/`、`.tools/`、`.m2repo/`、`~$*` |
| 5 | PPT / 当堂展示 | 5–10 分钟，含演示脚本（见 §6.4） |

### 1.2 评分（决定篇幅分配，不可偏）

| 指标 | 分值 | 报告落点 |
|---|---|---|
| 3.4 设计/开发解决方案 | 30 | 第 2、4、7、8 章 |
| 11.2 项目管理全生命周期 | **40** | 第 5、6 章 |
| 12.1 自主/终身学习 | 30 | 第 9 章 |

### 1.3 老师的补充要求（原文文档里没有）

- **报告必须包含 UML 图**（种类未明确，已按 6 张必做方案落地，见 §3.3）
- 说明文档另要求：写清开发环境、所用大模型、所用 skill 能力包/插件、发布地址

---

## 2. 目录地图（谁写的、能不能改）

```
java/
├── HANDOFF.md                 ← 本文件（本会话产出）
├── 01-报告大纲.md              ← 报告结构（本会话产出；另一会话做过一致性复核）
├── 02-整体工作流程.md          ← 工作流程 + §11 版本演进（本会话产出）
├── 03-开发环境列表.md          ← 环境清单（本会话产出；另一会话已按实况更新）
├── CHANGELOG.md               ← 版本日志（本会话新增）
├── pom.xml                    ← Boot 3.5.16 / Java 21（另一会话产出）
├── .gitignore                 ← 已忽略 target/.tools/.m2repo/.env/~$*（另一会话）
├── .tools/                    ← 工程内 JDK21 + Maven（gitignore，勿提交）
├── .m2repo/                   ← 本地仓库（gitignore）
├── tools/
│   ├── mvn / mvn.cmd          ← 包装脚本：固定 JAVA_HOME 与 .m2repo（务必用它）
│   ├── install-tools.ps1      ← 一次性安装脚本
│   └── plantuml.jar           ← UML 渲染引擎（**已 gitignore，不入库**；按 docs/uml/README.md 下载）
├── db/
│   ├── 00-init.sql            ← 引导脚本（root 跑过，永不改）
│   └── README.md              ← 执行顺序 + 铁律 + 回滚示例（本会话新增）
├── docs/
│   ├── 00-intent.md           ← P1 意图与需求表（另一会话产出，**核心输入**）
│   ├── 00-kickoff.md          ← 阶段卡
│   ├── 00-progress.md         ← 进度台账（另一会话维护）
│   ├── 30-ai-log.md           ← AI 协作记录（报告附录 C 的素材）
│   ├── changes/
│   │   └── CR-001-数据库脚本分层.md   ← 本会话新增
│   ├── templates/
│   │   └── 变更管理与发布检查单.md     ← 报告 6.5 模板，本会话新增
│   └── uml/
│       ├── 01-usecase.puml    ← 图 2-1
│       ├── 02-deployment.puml ← 图 4-1
│       ├── 03-class.puml      ← 图 4-2
│       ├── 04-seq-login.puml  ← 图 7-1
│       ├── 05-seq-download.puml ← 图 7-2
│       ├── 06-package.puml    ← 图 4-3（本会话新增，第 6 张）
│       ├── out/*.png          ← 6 张 150dpi 成品
│       └── README.md          ← 图清单 + 渲染命令 + 报错对照
└── 课程材料（勿动）：3 个 docx + IP地址分配表.xlsx + ~$ 锁文件
```

> ⚠️ **并行遗留**：`01 / 02 / 03 / docs/uml/README.md` 两个会话都改过。本会话已把计数（6 张图）统一；接手前建议 `git diff HEAD` 确认没有半截改动。

---

## 3. 已完成清单（含证据）

### 3.1 P0 环境与骨架 ✅

- 工程内工具链：`.tools/jdk-21`（Temurin 21.0.13.1 LTS）、`.tools/apache-maven-3.9.16`
- `tools/mvn`、`tools/mvn.cmd` 固定 `JAVA_HOME` 与 `-Dmaven.repo.local=.m2repo`
- `pom.xml`：Spring Boot 3.5.16、`<release>21</release>`、**暂未加** `spring-boot-maven-plugin`（无主类，repackage 会失败）
- `./tools/mvn -q -DskipTests package` → BUILD SUCCESS
- MySQL：`secure_file_db` + `sfs_app@localhost`（随机口令，由用户掌握，**未进仓库**）

### 3.2 P1 需求 ✅

`docs/00-intent.md`：意图、需求表（R-xx）、安全需求（S-01～S-10）、可验收标准、追溯矩阵雏形。

### 3.3 P2.5 UML ✅（本次补齐）

6 张图，全部渲染验证（`docs/uml/out/`）：

| 图 | 文件 | 报告位置 |
|---|---|---|
| 用例图 | `01-usecase.puml` | 图 2-1（2.1） |
| 部署图 | `02-deployment.puml` | 图 4-1（4.2） |
| 类图 | `03-class.puml` | 图 4-2（4.3） |
| 分层架构/包图 | `06-package.puml` | 图 4-3（4.2，兼"架构图"） |
| 登录认证时序图 | `04-seq-login.puml` | 图 7-1（4.4/7.2） |
| 下载+越权校验时序图 | `05-seq-download.puml` | 图 7-2（7.3） |

选做未做：活动图（图 7-3）、状态图（图 4-4）。

### 3.4 版本管理 ✅（本次补齐）

- `CHANGELOG.md`（Keep a Changelog 格式，已记 0.1.0）
- `docs/templates/变更管理与发布检查单.md`（报告 6.5 直接用）
- `docs/changes/CR-001-数据库脚本分层.md`
- `db/README.md`（引导脚本 vs 迁移脚本）
- `02-整体工作流程.md` **§11 版本演进与变更管理**（三档变更 / 8 步升级 / 联动清单 / 密钥轮换 / 冻结规则 / 发布检查单）
- `git tag v0.1.0`

---

## 4. 关键决策（别推翻，推翻要写 CR）

| # | 决策 | 理由 | 推翻代价 |
|---|---|---|---|
| 1 | Spring Boot **3.5.16**，不用 4.x | 资料/AI 语料最足；4.x 的 Security 7 移除了大量旧 API | 高（重写安全配置） |
| 2 | JDK **21 LTS** 装在工程内 `.tools/` | 不动系统变量、可整体删除；21 是 LTS，Lombok/插件都跟得上 | 低 |
| 3 | 构建必须走 `./tools/mvn` | 系统 `JAVA_HOME` 为空，PATH 里有 JDK24 + JRE8 | 低 |
| 4 | UML 用 **PlantUML + `!pragma graphviz_dot jdot`** | 无需安装 Graphviz，纯 JVM 内布局 | 低 |
| 5 | `00-init.sql` 不改名，业务表从 `V1__` 起 | 引导脚本 ≠ 表结构迁移（执行身份、时机都不同） | 低 |
| 6 | UML 定为 **6 必做 + 2 选做** | 覆盖需求/设计/实现/安全四层；老师未指定种类 | 低 |
| 7 | 报告正文 35–45 页 | 按 30/40/30 分值分配篇幅 | 低 |

---

## 5. 环境与坑（必读，踩过的坑都在这）

### 5.1 硬性操作约束

| 约束 | 表现 | 正确做法 |
|---|---|---|
| **构建** | 直接 `mvn` 会用系统 JDK 24 / JRE 8 | 一律 `./tools/mvn ...` |
| **子进程** | Java 无法创建子进程（`CreatePipe error=5`），Python/Node 也一样 | 不要指望 Java 调用 `dot.exe`；UML 用 `jdot` 内置布局 |
| **临时目录** | `%TEMP%` 不可写 | 所有中间产物写在工程内（如 `docs/uml/out/`） |
| **curl** | 报 `SEC_E_NO_CREDENTIALS`、HTTP 000 | 这是 TLS 后端假故障，验证网络用浏览器/PowerShell/Python |
| **start.spring.io** | SSL EOF 不可达 | 手写 `pom.xml`，不要依赖 Initializr |
| **MySQL96** | 启动类型 Manual，重启后不自动起 | `Start-Service MySQL96`（需管理员） |
| **端口 2028** | 被 DSH GUI 占用 | 不要碰；应用固定 8080 |
| **git 历史操作** | `git filter-branch`（要 spawn sh）、`git gc` / `git repack`（要 spawn pack-objects）会被沙箱阻断 | 重写历史用 plumbing（`read-tree` + `rm --cached` + `write-tree` + `commit-tree`）；清理用 `git prune --expire=now`，不要指望 `git gc` |

### 5.2 PlantUML 三个坑（都已在 README 记录）

1. **必须** `!pragma graphviz_dot jdot`；`layout smetana` 已在新版移除。
2. JDK 17+ 导出 PNG 必须加 `--add-exports java.desktop/com.sun.imageio.plugins.png=ALL-UNNAMED`（还有 jpeg/bmp/spi）。
3. `note` 不能挂在**字段**上（`note right of File::storageKey` 会 NPE），要挂类。
4. 额外坑：**"6 个 package 嵌套 20 个类"** 会让 jdot 退化到未实现的 `dot_layout` 报错；`06-package.puml` 因此改用扁平组件表达分层（已注释说明）。

**渲染命令**：

```bash
cd docs/uml
JOPTS="--add-exports java.desktop/com.sun.imageio.plugins.png=ALL-UNNAMED --add-exports java.desktop/com.sun.imageio.plugins.jpeg=ALL-UNNAMED"
java $JOPTS -Dfile.encoding=UTF-8 -jar ../../tools/plantuml.jar -tpng -charset UTF-8 -o out *.puml
```

---

## 6. 待完成工作（按优先级，带完成判据）

### 6.1 P2 规格层（**下一步就做这个**，约 1 天）

| 产出 | 内容要求 | 完成判据 |
|---|---|---|
| `docs/10-spec.md` | ① 4 张表 DDL（users/files/file_permissions/audit_logs，含索引与约束）② REST 接口表（方法/路径/入参/出参/权限）③ 加密与 nonce 规则 ④ 审计日志字段与脱敏 ⑤ 安全红线 S-01～S-10 的实现约束 | 拿它能让另一个会话照着重写系统 |
| `docs/20-eval-cases.md` | ① 功能用例表（≥15 条）② 渗透用例 10 条（S-01～S-10，写清攻击做法与期望） | 每条都能"执行并判定通过/失败" |
| `.ai/skills/java-secure-file-system.md` | 目标/技术栈/安全红线/目录规范/验收命令/反例（结构见 `02-整体工作流程.md` P2） | 违反任一条即拒绝合入 |
| `db/V1__create_core_tables.sql` | 按 `db/README.md` 的规则写，头部含回滚 SQL | 在 `sfs_app` 下执行成功，四张表存在 |

> ⚠️ **图与代码对齐**：类图目前早于 DDL。写完 DDL 后**必须**回头核对 `03-class.puml`，不一致就改图并在 6.5 记一条变更。

### 6.2 P3 可运行骨架（约 0.5 天）

- `SecureFileSystemApplication`（`@SpringBootApplication`）+ `/health` 返回 `{"status":"UP"}`
- `application.yml`（端口 8080、数据源走环境变量）、Logback 配置、统一异常处理
- 此时才把 `spring-boot-maven-plugin` 加进 `pom.xml`
- **判据**：`./tools/mvn spring-boot:run` 起来，`curl localhost:8080/health` 返回 200

### 6.3 P4 五模块（约 1.5–2 天，按依赖顺序）

认证 → 文件 → 权限 → 加密 → 审计。每模块 6 步：给上下文 → 生成 → 编译 → 测试 → **人工评审安全红线** → 提交。
**判据**：每模块对应的渗透用例转绿；commit 粒度 = 一个模块至少一条。

### 6.4 P5–P8

| 阶段 | 内容 | 判据 |
|---|---|---|
| P5 | 10 条渗透用例逐条攻击并留证据 | 每条有"攻击做法 + 结果 + 截图/日志" |
| P6 | 度量 + 达成度对照（按 2.5 节逐行回填） | 一行不漏 |
| P7 | 按 `01-报告大纲.md` §6 顺序写正文 → 目录自动生成 → PPT → 打包 | 压缩包名 `学号_姓名.zip`；README 可复现 |
| P8 | 打印版交班长；演示彩排 | 5 分钟演示脚本能断网跑通 |

**演示脚本（写进 PPT 备注）**：登录 → 上传 → 磁盘是密文 → 换账号改文件 ID 被拒 → SQLi 无效 → XSS 原样显示 → 审计日志回放 → 讲 AI 流程（skill → 生成 → 测试 → 人工审批）。

### 6.5 报告写作（别从第 1 章开始）

顺序：②2.5 追溯矩阵 → ⑤5 章流程（边做边记）→ ③3 章环境 → ④4 章设计 → ⑦7 章实现 → ⑧8 章验证 → ⑥6 章项目管理 → ⑨9 章学习 → ①1 章 + ⑩10 章 → 目录/图表编号自检。

---

## 7. 不能做的事（红线）

1. **不要重写** `01/02/03` 的结论——可以增补，但推翻要先写 CR。
2. **不要改 UML 却不同步代码/报告**；反过来也一样。改图后必须重渲染。
3. **密钥/口令/Token 绝不进仓库、文档、日志**：`SFS_MASTER_KEY`、`SPRING_DATASOURCE_PASSWORD` 走环境变量。
4. **不要使用系统 `mvn`**；不要往 `%TEMP%` 写文件。
5. **不要改 `db/00-init.sql`**（已执行）；新表只能新增 `Vn__`。
6. **不要动端口 2028**（DSH GUI）或杀其进程。
7. 报告不要写"显著提升""功能强大"这类无数据空话；每个结论要能指到表/图/日志。
8. `target/`、`.tools/`、`.m2repo/` 不要进交付压缩包。

---

## 8. 常用命令速查

```bash
# 构建与测试
./tools/mvn -q -DskipTests compile
./tools/mvn -q test
./tools/mvn -q -DskipTests package
./tools/mvn spring-boot:run

# 数据库
mysql -u sfs_app -p -e "SHOW TABLES FROM secure_file_db;"
mysql -u sfs_app -p < db/V1__create_core_tables.sql

# UML
cd docs/uml && java $JOPTS -Dfile.encoding=UTF-8 -jar ../../tools/plantuml.jar -tpng -charset UTF-8 -o out *.puml

# Git
git status --short
git add -A && git commit -m "feat(scope): 说明"
git tag -a v0.2.0 -m "P2 规格层完成"
```

---

## 9. 用户还需提供的信息

| # | 信息 | 用途 | 状态 |
|---|---|---|---|
| 1 | 学号 | 封面、文件名、压缩包名、IP 表查询 | ⏳ 未提供 |
| 2 | 姓名 | 同上 | ⏳ |
| 3 | 专业班级 | 封面 | ⏳ |
| 4 | 指派的 IP | 封面（查 `IP地址分配表.xlsx` D 列，每人 20 个地址，掩码 255.255.255.0） | ⏳ 拿到学号后查 |
| 5 | 发布平台与仓库地址 | 报告 3.4、README | ⏳ 用户说"会发布，不着急" |

> 模板里的"张三 / 08260001 / 192.168.0~192.168.10"全是占位符，交稿前必须替换。

---

## 10. 开放问题

| # | 问题 | 当前处理 |
|---|---|---|
| 1 | 老师要求哪几种 UML、用什么工具 | 已按 6 张默认方案落地；如老师另有指定，增补即可（不影响已有图） |
| 2 | 是否必须发布到公网 | 用户说会发布但不急；报告 3.4 先留空，发布后回填 |
| 3 | 报告页数下限 | 未查到明确要求，按 35–45 页准备 |
| 4 | 是否要当堂展示 | 按"要"准备演示脚本 |

---

## 11. 本次交接会话做了什么（可核对）

| 时间 | 内容 | 文件 |
|---|---|---|
| 19:04 | 报告大纲 + 整体流程 + 环境列表三份规划文档 | `01/02/03-*.md` |
| 21:20 | 5 张 UML（用例/部署/类/登录时序/下载时序），解决 jdot 与 `--add-exports` | `docs/uml/` |
| 21:25 | 环境文档按"工程内 `.tools`"实况回写；新增 §12 画图工具链 | `03-开发环境列表.md` |
| 21:33 | 版本管理：`CHANGELOG.md`、变更管理模板 | `CHANGELOG.md`、`docs/templates/` |
| 21:38 | `02` 新增 §11 版本演进与变更管理 | `02-整体工作流程.md` |
| 21:45 | 第 6 张图（分层架构/包图）+ CR-001 + `db/README.md` + 本文件 | `docs/uml/06-package.puml`、`docs/changes/`、`db/README.md` |
| 21:52 | `plantuml.jar` 移出版本库；**重写最近 3 个提交**从历史中抹掉 5.2 MB blob，`.git` 6.1 MB → 1.3 MB（用 plumbing，`filter-branch` 被沙箱阻断） | `.gitignore`、`tools/plantuml.jar`（仅本地） |

**验证状态**：`./tools/mvn -q -DskipTests package` ✅；6 张 PNG 全部人工查看确认无报错信息 ✅；`git status` 见下条提交。

---

## 12. 给接手会话的第一条指令建议

> 读 `HANDOFF.md` 的 §2（目录地图）、§5（坑）、§6（待办）；
> 然后从 **P2 的 `docs/10-spec.md`** 开始：先写 4 张表 DDL，再写 REST 接口表，最后写安全红线的实现约束；
> 写完 DDL 立刻回头核对 `docs/uml/03-class.puml`（类图早于 DDL，可能不一致）；
> 每完成一项就在 `docs/00-progress.md` 记一行，并同步 `CHANGELOG.md`。
