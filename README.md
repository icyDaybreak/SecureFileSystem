# 安全文件管理系统（Secure File System）

一个可本地运行的多用户文件管理系统：注册、登录、上传、授权、下载、删除、审计。文件以 AES-256-GCM 加密后存放在 Web 根目录之外；权限判定全部在服务端完成；关键动作写入审计日志并脱敏。

- 技术栈：JDK 21、Spring Boot 3.5.16、Spring Security 6.5、MyBatis 3.0.5、MySQL 9.x、Thymeleaf
- 测试：92 条自动化用例（JUnit 5 + MockMvc + 真实端口）
- 交付物：本 README、`dist/学号_姓名.zip`；最终报告 `docs/report/报告.md` 不入库，随提交材料单独提供

> 本文按“干净机器”视角编写：从装 JDK/Maven 开始，到浏览器登录、上传下载、跑通测试为止。

## 0. 仓库导航

| 路径 | 内容 |
|---|---|
| `docs/00-intent.md` | 需求与成功标准（G1–G3、R、NFR、S 与追溯矩阵） |
| `docs/10-spec.md` | 详细设计：DDL、接口、错误码、加密格式 |
| `docs/20-eval-cases.md` | 验收用例（TC-R / TC-S） |
| `docs/00-progress.md` | 进度台账（状态唯一源） |
| `docs/reviews/README.md` | 各阶段复核/审计文档索引 |
| `docs/00-doc-style.md` | 文档格式约定与自检命令 |
| `docs/uml/` | PlantUML 图与渲染说明 |
| `tools/` | 构建、演示、复核脚本（`docstyle.py` 检查文档格式） |

---

## 1. 前置条件

| 组件 | 版本 | 说明 |
|---|---|---|
| 操作系统 | Windows 10/11（64 位） | Linux/macOS 可用 bash 版 `tools/mvn`，但本文以 Windows 为例 |
| JDK | **21**（Temurin 21.0.13.1 验证通过） | 必须是 21；更高版本未验证 |
| Maven | 3.9+（3.9.16 验证通过） | 只用于构建，运行时不需要 |
| MySQL | 9.x（8.0.18+ 亦可） | 需要支持 `CHECK` 约束；`BY RANDOM PASSWORD` 需 8.0.18+ |
| 端口 | 8080 空闲 | 可用 `--server.port` 改 |

工程内自带 `.tools/jdk-21` 与 `.tools/apache-maven-3.9.16` 时，`tools\mvn.cmd`、`tools\run-dev.cmd` 会优先使用它们；**交付 zip 不含 `.tools/`**，此时脚本自动回退到系统 `java` / `mvn`。因此干净机器只需把 JDK 21 与 Maven 3.9+ 装好并加入 `PATH`。

检查：

```bat
java -version
mvn -v
```

`java -version` 应显示 21；`mvn -v` 应显示 3.9+ 且识别到 JDK 21。

---

## 2. 建库（只做一次）

用 MySQL 的 **root** 账号执行 `db/00-init.sql`：

```bat
mysql -u root -p < db\00-init.sql
```

脚本会：

1. 创建数据库 `secure_file_db`（utf8mb4）；
2. 创建应用账号 `sfs_app`，口令由 `BY RANDOM PASSWORD` 生成；
3. **在终端打印一次该随机口令**，请立即记下；
4. 授予 `SELECT/INSERT/UPDATE/DELETE/CREATE/ALTER/DROP/INDEX/REFERENCES`。

然后用 `sfs_app` 执行建表脚本：

```bat
mysql -u sfs_app -p secure_file_db < db\V1__create_core_tables.sql
```

看到 4 张表即成功：

```bat
mysql -u sfs_app -p -e "SHOW TABLES;" secure_file_db
```

期望输出：`audit_logs`、`file_permissions`、`files`、`users`。

> 应用**不会自动建表**（没有 Flyway）。跳过这一步会在启动后报 `Table 'secure_file_db.users' doesn't exist`。
> `db/00-init.sql` 永不修改；后续结构变更只新增 `V2__*.sql`，每个 Vn 配回滚脚本，规则见 `db/README.md`。

---

## 3. 设置环境变量

打开一个新的 cmd 窗口（或 PowerShell），设置以下变量。**每次新开终端都要重设**，除非写进系统环境变量。

### 3.1 主密钥（必填）

`SFS_MASTER_KEY` 必须是 **Base64 编码的 32 字节**（AES-256）。生成方式任选：

```powershell
# PowerShell
$b = New-Object byte[] 32
[Security.Cryptography.RandomNumberGenerator]::Create().GetBytes($b)
[Convert]::ToBase64String($b)
```

```bash
# Git Bash / WSL
openssl rand -base64 32
```

设置（cmd）：

```bat
set SFS_MASTER_KEY=<上一步输出的 Base64 字符串>
```

PowerShell：

```powershell
$env:SFS_MASTER_KEY = "<上一步输出的 Base64 字符串>"
```

> 缺失、长度不是 32 字节、Base64 非法，应用都会**启动失败**并只输出一条冻结消息。这是有意设计（NFR-08），不要试图跳过。
> 该密钥只用于本地演示；换密钥后旧密文无法解密，需清空 `storage/` 与 `files` 表重来。

### 3.2 数据库口令（必填）

```bat
set SPRING_DATASOURCE_PASSWORD=<第 2 步中 sfs_app 的随机口令>
```

连接串与用户名有默认值，一般不用改：

```bat
set SPRING_DATASOURCE_URL=jdbc:mysql://127.0.0.1:3306/secure_file_db?useUnicode=true&characterEncoding=UTF-8&serverTimezone=Asia/Shanghai&useSSL=false&allowPublicKeyRetrieval=true
set SPRING_DATASOURCE_USERNAME=sfs_app
```

### 3.3 初始管理员（建议设置）

```bat
set SFS_BOOTSTRAP_ADMIN_USERNAME=admin
set SFS_BOOTSTRAP_ADMIN_PASSWORD=<至少 8 位，含字母与数字>
```

首次启动时，若该用户名不存在，应用会创建管理员（BCrypt cost 10），**不会把明文口令写入日志**。两个变量都为空则不创建管理员，此时只能先注册普通用户。

### 3.4 可选

```bat
set SFS_STORAGE_ROOT=./storage
set SERVER_PORT=8080
```

`SFS_STORAGE_ROOT` 默认 `./storage`（相对启动目录），必须位于 Web 根之外；不要指向 `src/main/resources/static`。

---

## 4. 启动

```bat
tools\run-dev.cmd
```

首次运行会先执行 `tools\mvn.cmd -q -DskipTests package`，然后启动 `target/secure-file-system-0.1.0-SNAPSHOT.jar`。看到类似日志即成功：

```text
Tomcat started on port 8080 (http) with context path '/'
```

浏览器打开：

```text
http://127.0.0.1:8080
```

- 管理员：用 3.3 设置的账号登录，可进“用户管理”“审计日志”；
- 普通用户：点“注册”，用户名 4–32 字符、口令至少 8 位且含字母与数字；
- 登录后：上传（≤10 MB，8 类白名单扩展名）→ 列表 → 详情 → 下载 → 删除；
- 授权：在文件详情页把 VIEW 或 DOWNLOAD 授予另一个已启用账户；接收者不能转授；
- 退出：右上角“退出登录”，旧会话立即失效。

停止：在启动窗口按 `Ctrl+C`。

### 4.1 不想用脚本？

```bat
tools\mvn.cmd -q -DskipTests package
java -jar target\secure-file-system-0.1.0-SNAPSHOT.jar
```

`tools\mvn.cmd` 默认带 `-Psandbox`（在 Maven JVM 内跑测试，适应当前沙箱）。普通机器上可去掉该 profile，使用标准 fork：

```bat
mvn -q test
```

---

## 5. 跑测试

```bat
tools\mvn.cmd -q test
```

期望：

```text
Tests run: 92, Failures: 0, Errors: 0, Skipped: 0
```

测试需要数据库（默认连 `secure_file_db`）与 `SFS_MASTER_KEY`、`SPRING_DATASOURCE_PASSWORD`。若在 Git Bash 中跑，可先：

```bash
set -a; . target/test-env.sh; set +a
MSYS_NO_PATHCONV=1 cmd.exe /c "tools\\mvn.cmd -q test"
```

测试使用 `target/test-storage`，不会污染 `storage/`；测试库数据由测试基类清理。

---

## 6. 常见错误

| 现象 | 原因 | 处理 |
|---|---|---|
| 启动即退出，只有一条“master key”相关消息 | 缺 `SFS_MASTER_KEY` / 不是 32 字节 Base64 | 按 3.1 重新生成并设置；不要打印密钥 |
| `Access denied for user 'sfs_app'@'localhost'` | 口令错，或没执行 `00-init.sql` | 重跑初始化，或改正 `SPRING_DATASOURCE_PASSWORD` |
| `Unknown database 'secure_file_db'` | 没建库 | 用 root 执行 `db/00-init.sql` |
| `Table 'secure_file_db.users' doesn't exist` | 只建库没建表 | 用 `sfs_app` 执行 `db\V1__create_core_tables.sql` |
| `Port 8080 was already in use` | 端口被占 | `netstat -ano | findstr :8080` 找到 PID 并结束，或 `set SERVER_PORT=8081` |
| `mvn` 不是内部或外部命令 | 系统没装 Maven，且 zip 不含 `.tools/` | 安装 Maven 3.9+ 并加入 `PATH`，或把 `.tools/apache-maven-3.9.16` 放回工程 |
| `java` 版本是 8/17/24 | 系统默认 JDK 不是 21 | 设 `JAVA_HOME` 指向 JDK 21，并确认 `PATH` 中 `java` 是 21 |
| 测试报 `CreatePipe error=5` | 沙箱禁止 Surefire 子 JVM | 用 `tools\mvn.cmd`（默认 `-Psandbox`） |
| 上传返回 413 | 文件超过 10 MB | 换小文件；上限由 `spring.servlet.multipart.max-file-size=12MB` 与业务 10 MB 双控 |
| 下载 409 | 密文被篡改 / nonce 不匹配 | 这是完整性保护；删掉该文件重新上传 |
| 中文文件名下载乱码 | 客户端不支持 RFC 5987 | 换 Chrome/Edge/Firefox 新版本；服务端已给 ASCII 回退 |

---

## 7. 目录结构

```text
.
├── pom.xml
├── README.md
├── db/
│   ├── 00-init.sql              # 建库、建应用账号（root 执行）
│   ├── V1__create_core_tables.sql
│   └── README.md
├── src/main/java/com/sfs/       # config/controller/service/mapper/entity/dto/security/crypto/storage/audit
├── src/main/resources/          # application.yml、logback-spring.xml、mapper XML、templates、static
├── src/test/java/com/sfs/       # acceptance + unit，92 条
├── tools/
│   ├── mvn.cmd / mvn            # 构建包装器（默认 -Psandbox，缺 .tools 时回退系统 mvn）
│   └── run-dev.cmd / .ps1       # 打包并启动
└── docs/
    ├── report/报告.md
    └── uml/out/                 # 6 张 PNG
```

运行时生成（不入库、不进 zip）：`target/`、`storage/`、`logs/`。

---

## 8. 安全说明（部署前必读）

- 主密钥只从环境变量读取；仓库、配置、日志中 0 字面量。
- 落盘格式 `nonce(12) || ciphertext || tag(16)`，密文长度 = 明文 + 28。
- 文件级 403 与“文件不存在”同一响应体，防止枚举。
- 管理员**不能**读取非自己文件的明文；只能管理账户与查审计。
- 审计 fail-open：审计库短时不可用时业务继续，但日志会出现 `audit write failed action=...`；这不是静默失败。
- 本项目为课程演示，单实例部署；会话、限速、会话代际都在进程内，不要直接用于多节点生产。

---

## 9. 实测耗时（NFR-07）

- 实测日期：2026-11-29
- 机器：Windows 11（10.0.26200），16 GB 内存，本机 MySQL 9.6
- 起点：本机已装 JDK 21 与 Maven 3.9.16，MySQL 库/表已建，Maven 依赖已缓存；从零安装 JDK/Maven/MySQL 的时间另计（约 10–15 分钟）
- 步骤：解压 zip → 建库/建表（库已存在则跳过）→ 设 4 个环境变量 → `tools\run-dev.cmd` → 浏览器打开登录页
- 结果：**0.4 分钟（约 22 秒）** 到达登录页（健康检查 200 约 20 秒，含一次完整 Maven 构建）；登录后文件列表页 200
- 说明：本轮手工复核到登录页与列表页；上传、下载、删除由 92 条自动化用例覆盖（见第 7 节）
- 测试：`tools\mvn.cmd -q test` → 92/92 通过

> NFR-07 要求“新机 1 小时内跑起来”。上表是交付前在干净目录的实测记录；首次构建需下载依赖时通常再增加 1–3 分钟。若从零安装 JDK/Maven/MySQL，请把安装时间计入，仍应在 60 分钟内完成。严格意义上的“整机重装”未实测，因此报告 8.5 仍将 NFR-07 记为未达成，仅在本节补充交付后的实测数据。

---

## 10. 许可与致谢

课程设计项目，仅用于学习与演示。感谢 Spring、MyBatis、MySQL、PlantUML 等开源项目。
