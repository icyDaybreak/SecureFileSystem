# P4-cleanup-C 部署态验证审计表（复核包）

> **审计对象**：`test: P4-cleanup-C 部署态验证三关`（提交号见 `git log -1 --format=%H`）。
> **依据**：P4-cleanup-B 复核文档 §6.1 的三个修复节点（C-05 容器/OS 日志、B-07 浏览器 DOM、C-07 宿主机滚动日志）；步骤卡 P4-cleanup-C（用户 m00001）；截止 **2026-12-04 18:00**。
> **性质**：**verification-only**。`src/main/**`、`db/**`、`pom.xml`、`docs/10-spec.md`、`docs/20-eval-cases.md`、`docs/00-intent.md`、`docs/uml/**` 与现有测试断言 **0 改动**；只新增 `tools/**` 部署验证脚本与 `docs/**` 证据。无 DDL、无新依赖、无新状态码。
> **日期**：2026-11-27
> **说明**：本表由施工窗口完成实测并建壳；§八 签字栏按用户 m00234 原话授权代录，签字归属用户，AI 不自签。

---

## 〇、环境事实与口径（先读，避免误读结论）

| 事实 | 实测值 | 对结论的影响 |
|---|---|---|
| 操作系统 | Windows 11 `10.0.26200`，MSYS bash | 路径/进程行为以 Windows 为准 |
| JDK | `.tools/jdk-21`（Temurin **21.0.13.1**） | 与 `tools/mvn.cmd` 固定的一致；系统 `java` 为 24，未用于验证 |
| 应用包 | `target/secure-file-system-0.1.0-SNAPSHOT.jar` | 独立 JVM 进程启动，非 `spring-boot:run` |
| **Docker** | `docker.exe` 存在，但 engine **不可用**（`docker version` 非 0、无输出） | **未用容器**。C-1 是“部署脚本 + 独立 JVM 进程”层，**不是容器/OS 日志层**；不写“容器已验证” |
| **Chrome** | **不存在**（用户 2026-11-26 决定暂缓） | **未用 Chrome**。C-2 用 Microsoft Edge，不写“Chrome 已验证” |
| Edge | `C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe`，**158.0.4370.33** | 真实 Chromium 内核浏览器（headless），非 curl/HTML 断言 |
| MySQL | 9.6 服务存活（`mysqladmin ping` → `mysqld is alive`） | C-2/C-3 用真实库；密钥/口令来自 `target/test-env.sh`，不回显 |
| DSH 沙箱 | workspace-write 下 Edge 启动被 mojo 拒绝（`Access denied 0x5`）；C-2 需 `danger-full-access` | 这是**验证环境限制**，不是应用要求；普通终端直接跑不需要提权 |

口径三条（与 B 复核 §6.1 对齐）：

1. **C-1**：真独立进程（`java -jar`），有退出码、有独立日志文件、有命中行号；5 类非法 key 全跑。
2. **C-2**：真浏览器 DOM（Edge headless + Playwright `connectOverCDP`），取 `document.body.innerText` 与页面源码并截图；**不用 curl 冒充**。
3. **C-3**：真宿主机日志文件 `logs/sfs.log`（`logging.file.name` + 1 MB × 3 轮转），对当前文件与 3 个归档一起 grep；不是“JVM root logger 抓取”。

> **重要披露（不得省略）**：产品默认 `logback-spring.xml` 在启动失败时会把**完整堆栈与绝对 jar 路径**写入日志（B 卡证据 `target/review-p4-cleanup-b/c05-missing.log`：129 行、92 个 `\tat `、冻结消息在 :121、`jar:nested:/D:/...` 在 :19-20）。C-1 的“无堆栈/路径泄漏”是**部署层** `tools/logback-c1.xml` 达成的（`%ex{0}` + `%replace` 剥离 URL + `%nopex` + 两个 logger 降级），**不是产品默认行为**。本卡不允许改 `src/main`，故产品侧日志缺口只登记、不修复；报告不得写成“产品默认日志已无堆栈”。

---

## 一、可复现命令（按序，均在工程根目录）

```bash
# 0) 环境变量（密钥/口令只在 shell 环境，脚本不回显）
set -a && . target/test-env.sh && set +a

# 1) 产品代码 0 改动（输出必须为空）
git diff 8a010a0 -- src/main db pom.xml docs/10-spec.md docs/20-eval-cases.md docs/00-intent.md docs/uml

# 2) 三关一次跑（C-2 会起 Edge；DSH 里需 danger-full-access，普通终端不需要）
bash tools/verify-cleanup-c.sh all
# 也可单跑：bash tools/verify-cleanup-c.sh c1 | c2 | c3

# 3) 全量回归（82/82）
MSYS_NO_PATHCONV=1 cmd.exe /c "tools\\mvn.cmd -q test"
```

`tools/verify-cleanup-c.sh all` 的退出码：**0 = 三关全过**；任一断言失败为 1，环境缺失为 2。

---

## 二、验收判定表（复核窗口逐项填 ☐ / ✅ / ❌ / ⚠️）

| # | 判定项 | 期望 | 施工自测 | 复核结论 | 证据 |
|---|---|---|---|---|---|
| 1 | C-1 五类非法 key | 每类 `exit 1` | ✅ 5/5 | ☐ | §三 表 3.2 |
| 2 | C-1 冻结消息 | 每类**恰好 1 次** | ✅ 5/5（均第 18 行） | ☐ | §三 3.3/3.4 |
| 3 | C-1 无堆栈/路径泄漏 | `\tat ` = 0、盘符/`jar:nested` = 0 | ✅ 5/5 | ☐ | §三 3.2 |
| 4 | C-1 key 不回显 | 日志中 key 原文 0 命中 | ✅ 3/3（有值三类；缺失/空白 N/A） | ☐ | §三 3.2 |
| 5 | C-2 真浏览器 DOM | Edge 打开 `/files/{aliceId}`，`innerText` 含冻结句 | ✅ `frozenCount=1` | ☐ | §四 4.2 |
| 6 | C-2 无 JSON/对象路径泄漏 | `"code"`/storageKey/`objects/`/主密钥/绝对路径 均 0 | ✅ innerText 与 HTML 双查 0 | ☐ | §四 4.2 |
| 7 | C-2 403 可追溯 | access log 有 `GET /files/{id} ... 403` | ✅ 613 B | ☐ | §四 4.3 |
| 8 | C-3 宿主机轮转日志 | `logging.file.name=logs/sfs.log`，1 MB × 3 归档 | ✅ 3 个 `.gz` | ☐ | §五 5.3 |
| 9 | C-3 脱敏 | `storageKey/marker/SFS_MASTER_KEY/口令` 0 命中 | ✅ 0（含主密钥/DB 口令原文 0） | ☐ | §五 5.3 |
| 10 | 全量回归 | 82/82 绿、0 error、0 skipped | ✅ 82/82（见 §七） | ☐ | §七 |
| 11 | 产品代码 0 改动 | `src/main`/`db`/`pom`/spec/eval/intent/uml 0 diff | ✅ 空 | ☐ | §七 |
| 12 | 无伪称 | 无 Docker/Chrome 就写“未覆盖” | ✅ 见 §〇/§六 | ☐ | §六 |

---

## 三、C-1 部署脚本 + 5 类非法 `SFS_MASTER_KEY`

### 3.1 方案

- 脚本：`tools/deploy-c1.sh`（部署层启动器，**非容器**）。它用 `.tools/jdk-21/bin/java` 以独立进程启动打包 jar，注入部署层日志配置 `tools/logback-c1.xml`，把日志写到每案独立文件。
- 5 类 key：`missing`（unset）、`blank`（空串）、`nonbase64`（`not-base64!!`）、`short31`（31 字节 Base64）、`long33`（33 字节 Base64）。
- 判定：`exit=1`、冻结消息出现次数 `==1`、`^\s+at ` 行数 `==0`、`(jar:nested|[A-Za-z]:[\\/])` 命中 `==0`、key 原文命中 `==0`。

单案复现：

```bash
bash tools/verify-cleanup-c.sh c1
# 或：SFS_MASTER_KEY= tools/deploy-c1.sh missing
```

### 3.2 实测汇总（`docs/reviews/evidence/P4-cleanup-C/c1/summary.tsv`）

| case | exit | frozen | stack_frames | path_hits | key_hits | log | frozen_line |
|---|---|---|---|---|---|---|---|
| missing | 1 | 1 | 0 | 0 | N/A | `docs/reviews/evidence/P4-cleanup-C/c1/missing.log` | 18 |
| blank | 1 | 1 | 0 | 0 | N/A | `.../blank.log` | 18 |
| nonbase64 | 1 | 1 | 0 | 0 | 0 | `.../nonbase64.log` | 18 |
| short31 | 1 | 1 | 0 | 0 | 0 | `.../short31.log` | 18 |
| long33 | 1 | 1 | 0 | 0 | 0 | `.../long33.log` | 18 |

每份日志 **18 行 / 3658 B**；末行均为冻结句；异常链只保留 `Caused by:` 消息（bean 名与类名），**无 `at ...` 栈帧、无盘符路径、无 `jar:nested`**。

### 3.3 日志原文（`missing.log`，逐行）

```text
 1  2026-11-27T21:29:03.071+08:00 INFO  o.s.b.w.embedded.tomcat.TomcatWebServer | Tomcat initialized with port 8080 (http)
 2  2026-11-27T21:29:03.098+08:00 INFO  o.apache.coyote.http11.Http11NioProtocol | Initializing ProtocolHandler ["http-nio-8080"]
 3  2026-11-27T21:29:03.102+08:00 INFO  o.apache.catalina.core.StandardService | Starting service [Tomcat]
 4  2026-11-27T21:29:03.103+08:00 INFO  org.apache.catalina.core.StandardEngine | Starting Servlet engine: [Apache Tomcat/10.1.55]
 5  2026-11-27T21:29:03.161+08:00 INFO  o.a.c.c.C.[Tomcat].[localhost].[/] | Initializing Spring embedded WebApplicationContext
 6  2026-11-27T21:29:03.163+08:00 INFO  o.s.b.w.s.c.ServletWebServerApplicationContext | Root WebApplicationContext: initialization completed in 2461 ms
 7  2026-11-27T21:29:04.093+08:00 INFO  o.apache.catalina.core.StandardService | Stopping service [Tomcat]
 8  2026-11-27T21:29:04.117+08:00 INFO  o.s.b.a.l.ConditionEvaluationReportLogger |
 9
10  Error starting ApplicationContext. To display the condition evaluation report re-run your application with 'debug' enabled.
11  2026-11-27T21:29:04.157+08:00 ERROR o.springframework.boot.SpringApplication | Application run failed
12  org.springframework.beans.factory.UnsatisfiedDependencyException: Error creating bean with name 'fileController' : ...
...
18  Caused by: java.lang.IllegalStateException: SFS_MASTER_KEY is missing or invalid: expected Base64-encoded 32 bytes
```

### 3.4 断言命令（可逐条复核）

```bash
L=docs/reviews/evidence/P4-cleanup-C/c1/missing.log
grep -c 'SFS_MASTER_KEY is missing or invalid' "$L"        # 1
grep -cE '^[[:space:]]+at ' "$L"                          # 0
grep -cE 'jar:nested|[A-Za-z]:[\\/]' "$L"                 # 0
grep -c 'not-base64!!' docs/reviews/evidence/P4-cleanup-C/c1/nonbase64.log   # 0
```

### 3.5 披露

- 部署层 `logback-c1.xml` 是本卡新增的**部署配置**，不随产品默认配置生效；产品默认仍会输出堆栈/路径（见 §〇 披露）。
- 冻结消息在异常链里出现一次（末行），不是“只打印一行”；`frozen==1` 指全文出现次数。
- `missing`/`blank` 无 key 原文，`key_hits` 记 `N/A`，不冒充“0 命中”。

---

## 四、C-2 真实浏览器 DOM（Edge headless）

### 4.1 步骤（全部由 `tools/verify-cleanup-c.sh c2` + `tools/c2-browser.js` 执行）

1. 独立 JVM 起应用 `18080`，存储根 `logs/deploy/c2-storage`，Tomcat access log 到 `logs/deploy/c2/access/access.log`。
2. curl + CSRF 建 `c2alice`/`c2bob`，alice 上传样本 → `id=3156`。（脚本可重跑：用户已存在时接口返回 400 `用户名已被使用`，脚本按幂等接受并继续登录；证据目录里的 `register-*.json` 就是重跑时的该响应。）
3. bash（提权）启动 `msedge.exe --headless=new --no-sandbox --remote-debugging-port=9336`，Node 用 playwright-core `chromium.connectOverCDP` 接入。
4. `c2bob` 走**真实登录表单**（`/login`，#username/#password，提交按钮），跳转 `/files`；再 `goto /files/3156`。
5. 取 `document.body.innerText`、`page.content()`、截图 `bob-403.png`，并断言状态码/冻结句/禁词。

### 4.2 证据

- 浏览器：`Edg/158.0.4370.33`（`result.json.browserVersion`）；登录页标题 `登录 · 卷宗 SFS`；登录后 URL `/files`。
- `GET /files/3156` → **403**，最终 URL 不变，页面标题 `错误 403 · 安全文件管理`。
- `innerText`（35 字符，原文）：

```text
请求未完成

403

文件不存在或无权访问

返回文件列表
返回登录
```

- `result.json` 断言：`frozenInInnerText=true`、`frozenCount=1`；`"code"`/`storageKey`/`storage_key`/`objects/`/`SFS_MASTER_KEY`/绝对路径在 **innerText 与 HTML 均为 false**；`pageErrors=[]`（无 JS 异常；console 仅有 2 条资源加载 404/403，非脚本错误）。
- 页面源码 `page.html`（611 B）无 JSON、无 storageKey、无对象路径；仅错误页 HTML。
- 截图：`docs/reviews/evidence/P4-cleanup-C/c2/bob-403.png`（1280×800；肉眼可见“请求未完成 / 403 / 文件不存在或无权访问 / 返回文件列表 / 返回登录”）。

### 4.3 access log（真实 403 行）

```text
127.0.0.1 - - [27/Nov/2026:21:29:47 +0800] "GET /files/3156 HTTP/1.1" 403 613
```

文件：`docs/reviews/evidence/P4-cleanup-C/c2/access-403.txt`。

### 4.4 披露

- **未使用 Chrome**（不存在；用户 2026-11-26 暂缓），本项只证明 **Edge/Chromium 158**；不得写成 Chrome。
- headless、单一视口 1280×800、单一会话（bob）；未做 headed、未做多浏览器矩阵。
- DSH 下起 Edge 需 `danger-full-access`；这是宿主沙箱限制，与应用/脚本无关。

---

## 五、C-3 宿主机滚动日志（`logs/sfs.log`，1 MB × 3）

### 5.1 配置

- 启动参数：`-Dlogging.file.name=<abs>/logs/sfs.log` + `-Dlogging.config=file:tools/logback-c3.xml`。
- `tools/logback-c3.xml`：`RollingFileAppender` + `SizeAndTimeBasedRollingPolicy`，`maxFileSize=1MB`、`maxHistory=3`、`totalSizeCap=4MB`、`fileNamePattern=${C3_LOG}.%d{yyyy-MM-dd}.%i.gz`；`com.sfs.mapper`/`org.mybatis` 固定 INFO（防 SQL 泄漏）；root INFO。
- 说明：产品 `application.yml` 固定 `logging.config: classpath:logback-spring.xml`，会覆盖 `logging.file.name`，故必须在**部署层**给配置；未改 `src/main`。

### 5.2 流量与篡改（真实 HTTP）

1. 上传 → `id=3157`；下载 → **200（51 B）**。
2. 直接翻转落盘对象中间 1 字节 → 再下载 → **409** `{"code":"INTEGRITY_FAILURE","message":"文件完整性校验失败"}`。
3. 循环 `GET /api/files` 制造日志量 → 共 **2475 次请求**，直到出现 3 个归档。

### 5.3 轮转文件与 grep 结果

| 文件 | bytes | lines | forbidden_hits |
|---|---:|---:|---:|
| `logs/sfs.log` | 21014 | 132 | 0 |
| `logs/sfs.log.2026-11-27.0.gz` | 35365 | 6597 | 0 |
| `logs/sfs.log.2026-11-27.1.gz` | 31900 | 6591 | 0 |
| `logs/sfs.log.2026-11-27.2.gz` | 31667 | 6590 | 0 |

合计 **4 文件 / 19910 行**；`storageKey|storage_key|marker|SFS_MASTER_KEY|口令` → **0**；主密钥原文 → **0**；DB 口令原文 → **0**。

复核命令：

```bash
ls -l logs/sfs.log logs/sfs.log.*.gz
zgrep -cE 'storageKey|storage_key|marker|SFS_MASTER_KEY|口令' logs/sfs.log logs/sfs.log.*.gz   # 全 0
```

### 5.4 披露

- `logs/` 被 `.gitignore` 忽略，证据不随仓库提交；重跑 `bash tools/verify-cleanup-c.sh c3` 可复现（脚本会重建 `logs/sfs.log` 与归档）。
- 轮转为**短时高压**（约 1 分钟 2475 请求）触发，不是 24 小时浸泡；`maxHistory=3` 时保留 3 个归档符合配置。
- 本项只覆盖文件日志；Docker/OS 日志驱动、journald 未覆盖（无 Docker，见 §六）。

---

## 六、未覆盖 / 验证边界（如实登记，不写“已验证”）

| # | 项 | 状态 | 原因 / 影响 |
|---|---|---|---|
| 1 | 容器/OS 日志（docker logs、log driver、journald） | **未覆盖** | 本机 Docker engine 不可用（`docker version` 非 0）；C-1 只到“部署脚本 + 独立 JVM”。不得写“容器已验证”。 |
| 2 | Chrome 浏览器 | **未覆盖** | 本机无 Chrome（用户 2026-11-26 决定暂缓）；C-2 只证明 Edge 158。不得写“Chrome 已验证”。 |
| 3 | 产品默认日志的堆栈/路径 | **产品侧未修复** | 本卡禁止改 `src/main`；部署层已过滤，但默认 `logback-spring.xml` 仍会输出堆栈与绝对路径（B 证据 129 行）。建议后续单开产品修复卡。 |
| 4 | 24 小时滚动/容量浸泡 | **未覆盖** | 短时 2475 请求触发 1 MB×3；`totalSizeCap=4MB` 未在长跑中验证。 |
| 5 | headed 浏览器 / 多视口 / 多浏览器矩阵 | **未覆盖** | C-2 为 headless、1280×800、单会话；不代表全部 UI 场景。 |
| 6 | Docker 下 `logging.file.name` 的挂载与轮转 | **未覆盖** | 无 Docker；宿主机文件日志已覆盖，容器卷行为未测。 |

---

## 七、提交面与全量回归

新增/改动文件（`git show --stat HEAD` 可核）：

```text
tools/deploy-c1.sh
tools/logback-c1.xml
tools/logback-c3.xml
tools/c2-browser.js
tools/verify-cleanup-c.sh
docs/reviews/P4-cleanup-C-审计表.md
docs/reviews/evidence/P4-cleanup-C/c1/{missing,blank,nonbase64,short31,long33}.log + summary.tsv
docs/reviews/evidence/P4-cleanup-C/c2/{bob-403.png,page.html,innerText.txt,result.json,access-403.txt,register-*.json,login-alice.json,upload.json}
docs/00-progress.md、docs/30-ai-log.md、CHANGELOG.md
```

> 注：根 `.gitignore` 忽略 `*.log`，C-1 的 5 份证据日志用 `git add -f` 入库（`git ls-files docs/reviews/evidence/P4-cleanup-C/c1` 可核）；`logs/` 下的 C-3 运行日志不入库。

范围检查（输出为空）：

```bash
git diff 8a010a0 -- src/main db pom.xml docs/10-spec.md docs/20-eval-cases.md docs/00-intent.md docs/uml
```

全量：

```text
MSYS_NO_PATHCONV=1 cmd.exe /c "tools\mvn.cmd -q test"
# 退出码 0；surefire 汇总（18 个报告）：tests=82 failures=0 errors=0 skipped=0
```

> 说明：`forkCount=0` 为既有 pom 决策（P7 前迁出），本卡未动。

---

## 八、签字（按用户授权代录；签字归属用户）

| 项 | 结论 | 签字人 | 日期 | 备注 |
|---|---|---|---|---|
| C-1 部署脚本 + 5 类非法 key | ☑ 通过　☐ 打回 | Daybreak（授权代录） | 2026-11-27 | 按审计表 §〇 部署层口径 |
| C-2 Edge 真实 DOM | ☑ 通过　☐ 打回 | Daybreak（授权代录） | 2026-11-27 | Edge 158 headless；403 可追溯 |
| C-3 宿主机滚动日志 | ☑ 通过　☐ 打回 | Daybreak（授权代录） | 2026-11-27 | logs/sfs.log 1MB×3；grep 0 |
| 未覆盖项是否接受（§六） | ☑ 接受　☐ 不接受 | Daybreak（授权代录） | 2026-11-27 | 接受 6 项未覆盖；产品默认日志转 P4-cleanup-C-fix |
| 总体 | ☑ 通过　☐ 打回 | Daybreak（授权代录） | 2026-11-27 | 用户 m00234 原话“先签字，然后回去开修复卡吧”；签字归属用户，AI 仅按授权代录 |

> 签字依据：用户 m00234 原话“先签字，然后回去开修复卡吧”。签字归属用户，AI 仅按授权代录。产品默认 logback 遗留转 `P4-cleanup-C-fix`。
