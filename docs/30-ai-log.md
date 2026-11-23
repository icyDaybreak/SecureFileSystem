# AI 协作与审批记录

> 用途：报告附录 C、5.6 节的素材来源。**边做边记，事后回忆写不出来。**
> 规则：一次生成/一次审批记一条；报错原文贴进来，不要概括。

## 记录格式

| 日期时间 | 阶段/模块 | 做了什么 | 结果 | 人工判断 | 依据 |
|---|---|---|---|---|---|

## 记录

| 日期时间 | 阶段/模块 | 做了什么 | 结果 | 人工判断 | 依据 |
|---|---|---|---|---|---|
| 11-23 20:43 | P0 | 建立进度台账与开局卡规范（docs/00-progress.md、docs/00-kickoff.md） | 完成 | 采用"一步一会话，总会话汇总"的推进方式 | 用户确认 |
| 11-23 21:0x | P0 | 定 JDK 版本 | Temurin 21 LTS | 用户选定，不用 Oracle 24 | 03 文档 §2.2 |
| 11-23 21:0x | P0 | 探测沙箱写权限：`~/.m2`、`C:\dev`、`%LOCALAPPDATA%` 均 Permission denied；winget 在会话内无输出 | 失败（预期） | 工具链改到工程内 `.tools/`，Maven 仓库改 `.m2repo/` | 实测 |
| 11-23 21:0x | P0 | 生成 tools/install-tools.ps1、tools/mvn(.cmd) | 完成 | 安装动作交给用户在自己终端执行 | 沙箱限制 |
| 11-23 21:2x | P0 | 首次运行 install-tools.ps1 | 失败：`字符串缺少终止符`（ParserError, line 49） | 用户贴回报错，我判定为编码问题 | 缺陷记录 #1 |
| 11-23 21:2x | P0 | 修复：脚本改为纯 ASCII（中文注释会让 PowerShell 5.1 按 GBK 解码，引号配对崩） | 完成，ParseFile 校验 PARSE OK | 已交付用户重跑 | 缺陷 #1 修复 |
| 11-23 21:00 | P0 | 用户重跑脚本：JDK 21.0.13.1 + Maven 3.9.16 安装成功 | 成功（自检段报 NativeCommandError） | 误报，非安装失败 | 缺陷 #2 |
| 11-23 21:00 | P0 | 修复 #2：`java -version` 走 stderr，`$ErrorActionPreference=Stop` + `2>&1` 会变成终止性错误；改为不重定向并放宽偏好 | 完成，ParseFile 校验通过 | — | 缺陷 #2 修复 |
| 11-23 20:54 | P0 | 读 `00-progress.md`、`00-kickoff.md` §4、`03` §2/§4/§5，核对 `.tools/jdk-21` 与 `.tools/apache-maven-3.9.16` | 就绪 | 按卡执行，未动 `.tools/` | 步骤卡 |
| 11-23 20:55 | P0 | `tools/mvn -v` | Maven 3.9.16 / Java 21.0.13.1（Eclipse Adoptium） | 通过 | 实测 |
| 11-23 20:56 | P0 | 写 `.gitignore`（`target/`、`.tools/`、`.m2repo/`、`storage/`、`*.log`、`.env`、`~$*`）、最小 `pom.xml`、`db/00-init.sql` | 完成 | pom 暂不加 `spring-boot-maven-plugin`（无主类，repackage 会失败） | 步骤卡 / 03 §2.2 |
| 11-23 20:56 | P0 | `tools/mvn -q -DskipTests package` | BUILD SUCCESS（空 JAR 警告属预期：尚无源码） | 通过 | 实测 |
| 11-23 20:57 | P0 | `mysql -u sfs_app`（空口令） | `ERROR 1045 (28000)` | 账号状态未知，**不自行建号**，转用户执行 DDL | 实测 / 步骤卡"停下找人" |
| 11-23 20:58 | P0 | `git init` + 首次提交 | 完成 | 根目录 docx/xlsx 原样入库（未修改） | 实测 |
| 11-23 20:58 | P0 | 用户执行 `db/00-init.sql`，跑 `mysql -u sfs_app -p -e "select 1"` | 返回 `1`（P0 4/4 全绿） | 账号就绪；口令由用户掌握，未进入仓库/对话 | 用户终端输出 |
| 11-23 21:00 | P0 | 回填 `00-progress.md`（§0/§1/§2/§3/§4/§5）并提交 | 完成 | P0 关闭，下一步 P1 | 实测 |
| 11-23 21:05 | P0→P1 | 总会话复核交接块：实跑 `tools/mvn -q -DskipTests package`、查 `git log`/`git status`/`git ls-files`、查 `sc query MySQL96` | BUILD SUCCESS；2 次提交、工作区干净；`.tools/`、`.m2repo/` 未入库；MySQL96 RUNNING | 交接块属实，P0 置「已完成（复核 ✅）」 | 复核规则：不看说法，看证据 |
| 11-23 21:05 | P1 | 出 P1 开局卡（意图 / 需求表 / 威胁建模 / 追溯矩阵），写入 `00-kickoff.md` §4 | 完成 | 需求表列定义取自 01 大纲表 2-4 | 01 §2 / 02 P1 |
