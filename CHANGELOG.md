# 更新日志（CHANGELOG）

本文件记录每一次版本变化。格式参考 [Keep a Changelog](https://keepachangelog.com/zh-CN/1.1.0/)，
版本号遵循语义化版本：`主版本.次版本.修订号`（MAJOR.MINOR.PATCH）。

> 规则：**已发布的版本条目不再修改**，只往上追加。
> 课程交付时，本文件可作为报告 6.5 节的辅助证据。

---

## [Unreleased]

### 已完成（待随下一版发布）
- **`tools/plantuml.jar` 移出版本库**（加入 `.gitignore`，约 5.4 MB），渲染命令与下载地址保留在 `docs/uml/README.md`
- 新增 **第 6 张 UML 图**：分层架构/包依赖（图 4-3），兼第 4 章"架构图"
- 新增 **版本管理三件套**：`CHANGELOG.md`、`git tag`、变更单模板
- 新增 **CR-001 数据库脚本分层**：`00-init.sql` 定位为引导脚本，业务表从 `V1__` 起编号
- 新增 `db/README.md`（执行顺序 + 铁律 + 回滚示例）
- 新增 `docs/templates/变更管理与发布检查单.md`（报告 6.5 模板）
- 02 新增 **§11 版本演进与变更管理**（三档变更、8 步升级、联动清单、密钥轮换、冻结规则）
- **P2 规格**：`docs/10-spec.md`（4 表 DDL / 17 个 API + 6 个页面路由 / 统一错误码 / AES-256-GCM / 审计白名单 / R-01…R-34 映射 34 行 / NFR-01 20 会话=5+5+10 并发参数）
- **P2 迁移脚本**：`db/V1__create_core_tables.sql`（users/files/file_permissions/audit_logs，头部含用途/执行命令/回滚 SQL；**待用户执行**）
- **P2 评测集**：`docs/20-eval-cases.md`（TC-R01…R34 + TC-S01…S13 = 47 条，手工用例含"输入/查看/判定"）
- **P2 skill 能力包**：`.ai/skills/java-secure-file-system.md`（6 段；6 条安全红线各配"会被拒绝"的代码片段）
- **P2 测试骨架**：`SfsApplication`（≤10 行）+ `src/test/java/com/sfs/acceptance/` 5 类 26 个 @Test；`tools/mvn -q test` 实跑 **26/26 失败、0 error**（接口未实现，符合"先红"）
- **P2 类图对齐**：`docs/uml/03-class.puml` 按 DDL 补 `nonce/sizeBytes/grantedBy/timestamps/actorName/resourceType/sourceIp/userAgent/reasonCode` 等，重渲染 `out/类图.png`

### 变更
- `pom.xml` 仅新增 3 个已批准依赖（web / test / security-test）；为适配沙箱无法 fork 子进程，Surefire 采用 `forkCount=0`，测试侧使用 Mockito subclass mock maker（均为构建/测试执行配置，不是业务依赖）

### 计划中（P3 起）
- P3 可运行骨架：`@SpringBootApplication` + `/health` + `application.yml` + 统一异常处理
- P3 依赖：`spring-boot-starter-security`、`spring-boot-starter-thymeleaf`、`mybatis-spring-boot-starter`、`mysql-connector-j`（需另行批准）
- P4 五模块：认证 → 文件 → 权限 → 加密 → 审计

---

## [0.1.0] - 2026-11-23

首个开发基线。只有工程骨架与文档，尚无业务代码。

### 新增
- **工程骨架**：`pom.xml`（Spring Boot 3.5.16，Java 21），Maven 目录结构
- **数据库脚本**：`db/00-init.sql`（建库 `secure_file_db` + 账号 `sfs_app`，随机口令；**不含业务表**，业务表见 `db/V1__create_core_tables.sql`，P2 产出）
- **工程内工具链**：`.tools/jdk-21`（Temurin 21.0.13.1 LTS）、`.tools/apache-maven-3.9.16`，
  由 `tools/install-tools.ps1` 安装；`tools/mvn`、`tools/mvn.cmd` 固定 `JAVA_HOME` 与本地仓库 `.m2repo/`
- **UML 设计图（5 张）**：`docs/uml/`
  - 用例图（图 2-1）、部署图（图 4-1）、类图（图 4-2）
  - 登录认证时序图（图 7-1）、下载与越权校验时序图（图 7-2）
  - 渲染引擎 `tools/plantuml.jar`，使用内置 `jdot` 布局，无需安装 Graphviz
- **需求文档**：`docs/00-intent.md`（意图、需求表、可验收标准）
- **流程文档**：`docs/00-kickoff.md`、`docs/00-progress.md`、`docs/30-ai-log.md`
- **报告规划**：`01-报告大纲.md`、`02-整体工作流程.md`、`03-开发环境列表.md`
- **变更管理模板**：`docs/templates/变更管理与发布检查单.md`

### 变更
- 工具链方案由"安装到系统"改为"装在工程内 `.tools/`"，不修改系统环境变量

### 修复
- PlantUML 在 JDK 21+ 导出 PNG 报 `IllegalAccessError`：改用 `--add-exports` 参数
- PlantUML 找不到 Graphviz：改用 `!pragma graphviz_dot jdot`（内置 Java 版布局引擎）

### 已知限制
- 系统 `JAVA_HOME` 为空，需通过 `tools/mvn` 调用，直接敲 `mvn` 会用到系统 JDK 24
- MySQL96 服务为手动启动类型，重启电脑后需 `Start-Service MySQL96`
- 业务表尚未创建（`V1__` 在 P3/P4 落地）

---

## 版本号对照

| 版本 | 阶段 | 里程碑 |
|---|---|---|
| 0.1.0 | P0–P1 + 设计图 | 骨架、需求、UML 就位 |
| 0.2.0 | P2–P3 | 规格、评测集、可启动骨架 |
| 0.3.0 | P4 | 五模块主体完成 |
| 0.9.0 | P5–P6 | 渗透验证、度量完成（候选发布） |
| 1.0.0 | P7–P8 | 首次交付（报告 + 工程 + PPT） |
