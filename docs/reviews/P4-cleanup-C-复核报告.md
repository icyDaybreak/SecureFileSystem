# P4-cleanup-C 部署态验证 复核报告

> 本报告由 AI 复核窗口独立复跑后生成；§十 签字栏按用户 m00234 原话授权代录，签字归属用户。
> 审计表 [`P4-cleanup-C-审计表.md`](P4-cleanup-C-审计表.md) §八 已同步；P5 准入按 §八 边界执行。

## 〇、元信息

| 项 | 内容 |
|---|---|
| 卡号 | P4-cleanup-C |
| 被复核提交 | `5eeaa34` `test: P4-cleanup-C 部署态验证三关` |
| 基线 | `8a010a0` |
| 复核日期 | 2026-11-27（Asia/Shanghai） |
| 复核窗口 | AI 复核（lead），非人工签字 |
| 复核方式 | 独立复跑 C-1 / C-2 / C-3 + 全量测试 + 证据比对；未只读施工日志 |
| 审计表 | [`docs/reviews/P4-cleanup-C-审计表.md`](P4-cleanup-C-审计表.md) |
| 技术结论 | **建议通过**（范围与边界见 §八；待人工签字） |

## 一、复核范围与独立性

- 被复核提交只动验证资产与文档：`CHANGELOG.md`、`docs/00-progress.md`、`docs/30-ai-log.md`、
  `docs/reviews/P4-cleanup-C-审计表.md`、`docs/reviews/evidence/P4-cleanup-C/**`、
  `tools/{deploy-c1.sh,logback-c1.xml,logback-c3.xml,c2-browser.js,verify-cleanup-c.sh}`；
  共 24 文件、+1167/−6。
- 产品代码/契约 0 改动（复核实测，输出为空）：

  ```bash
  git diff 8a010a0 -- src/main db pom.xml \
    docs/10-spec.md docs/20-eval-cases.md docs/00-intent.md docs/uml
  ```

- 本次复核没有修改 `src/main`、`db`、`pom.xml`、10-spec、20-eval、intent、uml，也没有改现有测试断言。
- 三次复跑都会重写 `docs/reviews/evidence/P4-cleanup-C/**`；复核前已备份、复核后已恢复，
  `git diff HEAD -- docs/reviews/evidence/P4-cleanup-C` 为空。复跑留档在 `logs/review-c/`
  （`logs/` 被 `.gitignore` 忽略）。
- 本报告只出文档；**复核回执尚未生成**，按卡要求等人工确认并给出逐字授权原话后再生成。

## 二、环境事实复核（不伪称）

| 项 | 复核窗口实测 | 结论 |
|---|---|---|
| Docker | `docker.exe` 存在（客户端 28.5.1），但 `docker version` 退出码 1，报 `error during connect: ... open //./pipe/dockerDesktopLinuxEngine: Access is denied.` | **未用容器**；C-1 只到“部署脚本 + 独立 JVM”层 |
| Chrome | `C:\Program Files\Google\Chrome\Application\chrome.exe`、`C:\Program Files (x86)\...` 均不存在 | **未用 Chrome**；不写 Chrome 验证的肯定结论 |
| Edge | `C:/Program Files (x86)/Microsoft/Edge/Application/msedge.exe`，版本 **158.0.4370.33** | C-2 唯一浏览器；headless + CDP 9336 |
| JDK | `openjdk version "21.0.13.1" 2026-11-17 LTS`，Temurin-21.0.13.1+2 | 与审计表一致 |
| MySQL | `mysql.exe Ver 9.6.0`；`mysqladmin ... ping` → `mysqld is alive` | 存活；口令由 `target/test-env.sh` 注入，未回显 |
| DSH 沙箱 | workspace-write 下 Edge 启动被 mojo 拒绝（`Access denied 0x5`）；C-2 需 `danger-full-access` | 与审计表 §〇 一致；普通终端不需要 |
| 端口 | 复核前 8080 / 18080 / 18081 / 9336 无监听 | 复跑未撞端口 |

## 三、必跑命令与全量回归

复核卡把 `.\tools\mvn.cmd -q test` 列为必跑命令。本次在 DSH bash 中的等价命令是：

```bash
set -a; . target/test-env.sh; set +a
MSYS_NO_PATHCONV=1 cmd.exe /c "tools\mvn.cmd -q test"
```

### 3.1 未加载 env 的裸跑（重要前提）

在全新 shell（未 source `target/test-env.sh`）直接执行 `tools\mvn.cmd -q test`：

```text
MVN_EXIT=1
Tests run: 82, Failures: 0, Errors: 79, Skipped: 0
Caused by: java.lang.IllegalStateException:
  SFS_MASTER_KEY is missing or invalid: expected Base64-encoded 32 bytes
  at com.sfs.crypto.MasterKeyProvider.invalid(MasterKeyProvider.java:68)
```

79 个 error 全部是同一根因：`SFS_MASTER_KEY` 未注入，Spring 上下文加载失败。这不是产品代码失败，
但说明“必跑命令”本身不自包含；审计表 §一 step 0 已写明先 `set -a && . target/test-env.sh && set +a`。

### 3.2 按审计表 step 0 加载 env 后

```text
MVN_EXIT=0
tests=82  failures=0  errors=0  skipped=0
```

18 个 surefire 报告逐个汇总，与施工声称一致。`forkCount=0` 是既有 pom 决策，本卡未动。
原始输出：`logs/mvn-review.log`。

**判定：✅ 82/82 绿、0 error、0 skipped（附 ⚠️：必须先加载 `target/test-env.sh`；裸跑会 79 error）。**

## 四、逐项判定（对应审计表 §二 12 项）

| # | 判定项 | 本次复核证据 | 判定 |
|---:|---|---|:---:|
| 1 | C-1 五类非法 key 每类 `exit 1` | `bash tools/verify-cleanup-c.sh c1` → `C1_EXIT=0`；`summary.tsv` 5 行 `exit_code=1`；见 §五 5.1 | ✅ |
| 2 | C-1 冻结消息每类恰好 1 次 | 5 份日志均 `frozen_count=1`、`frozen_line=18`；每份 18 行 / 3658 B；`missing.log:18` 原文见 §五 5.1 | ✅ |
| 3 | C-1 日志无堆栈/路径泄漏 | `stack_frames=0`、`path_hits=0`；断言见 §五 5.1 | ✅（⚠️ 仅部署层；产品默认见 §七 7.1） |
| 4 | C-1 key 原文不回显 | `nonbase64` / `short31` / `long33` 的 `key_hits=0`；`missing` / `blank` 为 N/A；断言用 `grep -cF` 字面匹配 | ✅ |
| 5 | C-2 真浏览器 DOM | Edge CDP `Edg/158.0.4370.33`；真实登录表单；`document.body.innerText` 原文 + 截图；见 §五 5.2 | ✅ |
| 6 | C-2 无 JSON/对象路径泄漏 | `"code"`、`storageKey`、`storage_key`、`objects/`、`SFS_MASTER_KEY` 在 innerText 与 HTML 均 false；`absolutePath` false；`pageErrors=[]` | ✅ |
| 7 | C-2 403 可追溯 | access log 原文 `127.0.0.1 - - [27/Nov/2026:21:44:22 +0800] "GET /files/3319 HTTP/1.1" 403 613`；`status=403`、`finalUrl=/files/3319` | ✅ |
| 8 | C-3 宿主机轮转日志 | `logs/sfs.log` + 3 个 `.gz`；4 文件 19910 行；归档解压后约 1 MiB；见 §五 5.3 | ✅（⚠️ `logs/` 未入库，见 §七 7.6） |
| 9 | C-3 脱敏 | 独立 grep：禁词正则 0、主密钥原文 0、DB 口令原文 0；`gzip -t` 全部通过 | ✅（⚠️ 同上） |
| 10 | 全量回归 82/82 绿 | 加载 env 后 `MVN_EXIT=0`、`tests=82 failures=0 errors=0 skipped=0` | ✅（⚠️ 需先加载 env，见 §三） |
| 11 | 产品代码 0 改动 | `git diff 8a010a0 -- src/main db pom.xml docs/...` 输出为空 | ✅ |
| 12 | 无伪称 | 文档只写“部署脚本 + 独立 JVM”“Edge 158”“未覆盖 Docker/Chrome”；见 §五 5.4 | ✅ |

## 五、特别复核项

### 5.1 C-1 是独立进程，不是 `mvn test` 内 fork

**代码路径。** `tools/verify-cleanup-c.sh` 的 `run_c1()` 对每个 case 在子 shell 中调用
`tools/deploy-c1.sh`：

```bash
( unset SFS_MASTER_KEY; C1_LOG="$log" "$ROOT/tools/deploy-c1.sh" ) >"$out/$name.stdout" 2>&1
# 或
( export SFS_MASTER_KEY="$key"; C1_LOG="$log" "$ROOT/tools/deploy-c1.sh" ) >"$out/$name.stdout" 2>&1
```

`tools/deploy-c1.sh` 末行是 `exec` 到独立 JVM：

```text
exec /d/Akira-ChansCSstudyfolder/java/.tools/jdk-21/bin/java \
  -Dfile.encoding=UTF-8 -Djava.io.tmpdir=... \
  -Dlogging.config=file:tools/logback-c1.xml \
  -Dc1.log=C:/Users/.../c1-trace2-app.log \
  -jar /d/Akira-ChansCSstudyfolder/java/target/secure-file-system-0.1.0-SNAPSHOT.jar \
  --spring.main.banner-mode=off
```

**运行时证据。** 用 `bash -x tools/deploy-c1.sh` 留 trace，并在运行中查询 `Get-Process java`：

```text
exec_trace（c1-trace.log:17）:
+ exec .../.tools/jdk-21/bin/java ... -jar .../secure-file-system-0.1.0-SNAPSHOT.jar ...

launcher_bash_pid=27408
java PID 33088   StartTime 2026/11/27 21:49:12
java_exit=1
java_log_lines=18
```

前一次独立探针同样捕获 `java` PID 43076（StartTime 2026/11/27 21:41:52），两次一致。
C-1 日志中 `grep -ciE 'surefire|junit|Tests run'` = **0**；日志是 `FileAppender` 产物，
不是 surefire 输出。Maven 进程在 C-1 复跑前已退出，C-1 由 `bash tools/verify-cleanup-c.sh c1`
直接启动 JVM，因此不可能是 `mvn test` 内 fork。

**exit code 与行号。** 5 个 case 的 `summary.tsv`：

```text
case      exit_code  frozen_count  stack_frames  path_hits  key_hits  frozen_line
missing   1          1             0             0          N/A       18
blank     1          1             0             0          N/A       18
nonbase64 1          1             0             0          0         18
short31   1          1             0             0          0         18
long33    1          1             0             0          0         18
```

断言（`tools/verify-cleanup-c.sh:112-113`）：

```bash
frames=$(grep -cE '^[[:space:]]+at ' "$log" 2>/dev/null || true)
paths=$(grep -cE '(jar:nested|[A-Za-z]:[\\/])' "$log" 2>/dev/null || true)
```

实测该 `paths` 正则对 `D:\foo`、`D:/foo`、`jar:nested:/D:/x` 均命中 1；5 份 C-1 日志的
`stack_frames` 与 `path_hits` 均为 0。

`missing.log` 第 18 行原文：

```text
Caused by: java.lang.IllegalStateException: SFS_MASTER_KEY is missing or invalid: expected Base64-encoded 32 bytes
```

**证据局限（如实登记）。** DSH 沙箱内 `ps -W` 未捕获、`tasklist` 与 `Get-CimInstance Win32_Process`
均被拒绝（Access denied）；本次用 `bash -x` 的 `exec` trace + `Get-Process` 的 PID/StartTime 证明。
若人工评审要求更强的父进程链证据，需在沙箱外（或 `danger-full-access`）用
`Get-CimInstance Win32_Process` / Process Explorer 复核；这属于复核环境限制，不是产品失败。

**判定：✅ 真独立 JVM 进程；exit code 1 与日志行号齐全；不是 `mvn test` 内 fork。**

### 5.2 C-2 是真 DOM，不是 curl 的 HTML

**执行路径。** `tools/verify-cleanup-c.sh c2` 启动 jar（18080），用真实 HTTP 注册/登录 c2alice、
c2bob，上传后启动 Edge headless（CDP 9336），由 `tools/c2-browser.js` 通过
`chromium.connectOverCDP(CDP_URL)` 接管；脚本用真实表单 `#username` / `#password` 提交登录，
再 `goto` 目标 URL，读取 `document.body.innerText`、`page.content()`，并整页截图。

**本次复跑结果。** `C2_EXIT=0`，上传 `id=3319`，Edge `Edg/158.0.4370.33`：

```json
{
  "status": 403,
  "finalUrl": "http://127.0.0.1:18080/files/3319",
  "pageTitle": "错误 403 · 安全文件管理",
  "innerTextLength": 35,
  "pass": true,
  "frozenCount": 1,
  "pageErrors": []
}
```

`innerText` 原文（逐字）：

```text
请求未完成

403

文件不存在或无权访问

返回文件列表
返回登录
```

**截图。** `docs/reviews/evidence/P4-cleanup-C/c2/bob-403.png`，1280×800，15642 B；
复核窗口实际打开查看，五行文字与上述 `innerText` 一致。复跑截图与施工截图的 SHA-256 完全相同：

```text
90751710ded1714eef4ec1ea36c750fc30066e342b736ffe677adc3852306735
```

`page.html`（`page.content()`）611 B，SHA-256 也与施工证据相同
（`b960b29c1c0ef1280be3b61a41cb9f3b4ddcbba20dfd75f98eba25007509b738`），内容只有错误页，
没有 JSON、`storageKey`、`objects/`、主密钥或绝对路径。`innerText.txt` 哈希同样一致
（`95ee183625476731f9d2cd2d0a9b15fb0d501c817b7f5e4c2f3ec21b5f7fd923`）。

**access log。** 真实 403 行：

```text
127.0.0.1 - - [27/Nov/2026:21:44:22 +0800] "GET /files/3319 HTTP/1.1" 403 613
```

`result.json` 的 `console` 记录到 404（加载资源，通常是 favicon）与 403（目标页）两条浏览器控制台
错误，但 `pageErrors=[]`，没有 JS 异常。审计表没有声称“console 无错误”，因此不构成虚假陈述；
建议后续把 404 资源名打印出来，避免读者误读。

**判定：✅ 真 Edge DOM + 真实截图；curl HTML 不是唯一证据；innerText/截图/HTML 三重一致。**

### 5.3 C-3 是真日志文件，轮转与 grep 均实测

**路径。** 宿主机文件：`D:/Akira-ChansCSstudyfolder/java/logs/sfs.log`（MSYS `/d/.../logs/sfs.log`）。
启动参数 `-Dlogging.file.name=<abs>/logs/sfs.log` + `-Dlogging.config=file:tools/logback-c3.xml`；
`SizeAndTimeBasedRollingPolicy`，`maxFileSize=1MB`、`maxHistory=3`、`totalSizeCap=4MB`。

**复核前先保留施工日志。** `logs/review-c/c3-before/` 中四个文件字节数与审计表 §5.3 完全一致：
`21014 / 35365 / 31900 / 31667`。说明审计表里的 C-3 数字不是事后编的。

**复跑。** `C3_EXIT=0`：上传 `id=3320` → 下载 200（51 B）→ 翻字节 → 409
`{"code":"INTEGRITY_FAILURE",...}`；循环 **2475 次**请求后出现 3 个归档。

| 文件 | 施工时 bytes | 复跑后 bytes | 复跑后 lines | 禁词命中 |
|---|---:|---:|---:|---:|
| `logs/sfs.log` | 21014 | 21014 | 132 | 0 |
| `logs/sfs.log.2026-11-27.0.gz` | 35365 | 35280 | 6597 | 0 |
| `logs/sfs.log.2026-11-27.1.gz` | 31900 | 31842 | 6591 | 0 |
| `logs/sfs.log.2026-11-27.2.gz` | 31667 | 31673 | 6590 | 0 |

字节数的少量差异来自 gzip 流/时间戳，**行数完全一致**：4 文件合计 **19910 行**。归档解压后大小：

```text
sfs.log.2026-11-27.0.gz  1048682 bytes
sfs.log.2026-11-27.1.gz  1048738 bytes
sfs.log.2026-11-27.2.gz  1048610 bytes
```

**独立 grep（复核窗口自己跑，不引用脚本结论）。**

```text
storageKey|storage_key|marker|SFS_MASTER_KEY|口令  → 4 个文件均 0
SFS_MASTER_KEY 原文（grep -cF）                    → 4 个文件均 0
SPRING_DATASOURCE_PASSWORD 原文（grep -cF）        → 4 个文件均 0
gzip -t                                            → 3 个归档全部 OK
```

原始输出：`logs/review-c/c3-grep.txt`、`logs/review-c/c3-rerun.out`。

**判定：✅ 真宿主机文件、真 1MB×3 轮转、真 grep 0。**
披露：`logs/` 被 `.gitignore` 忽略，C-3 证据不随仓库提交；本次复跑会把施工日志覆盖，
所以复核前备份、复核后保留在 `logs/review-c/c3-before/`。审计表 §5.4 已如实写明。

### 5.4 无伪称

- Docker：`docker version` 退出码 1，engine 不可用；复核与文档都没有把 C-1 写成容器验证。
  C-1 的表述是“部署脚本 + 独立 JVM”，与证据一致。
- Chrome：两个常规安装路径均不存在；C-2 只写 Edge 158。仓库内检索 C-1/C-2 的肯定性表述，
  只命中 kickoff 的禁止性条款与审计表的否定性说明，没有肯定性伪称。
- C-2 的 `result.json` 明确 `browserVersion` 为 Edge 版本；C-1 的 `stack_frames=0` 只针对
  `tools/logback-c1.xml` 产出的日志，审计表 §六 第 3 条已披露产品默认仍会输出堆栈/路径。

**判定：✅ 未发现伪称。**

### 5.5 产品代码 0 改动

复核实测（输出为空，`[scope_end]`）：

```bash
git diff 8a010a0 -- src/main db pom.xml \
  docs/10-spec.md docs/20-eval-cases.md docs/00-intent.md docs/uml
```

**判定：✅ 产品代码与契约 0 改动。**

## 六、复核证据清单

| 证据 | 路径 | 本次复核值 |
|---|---|---|
| 全量测试 | `logs/mvn-review.log` | `MVN_EXIT=0`；82/0/0/0 |
| C-1 复跑输出 | `logs/review-c/c1-rerun.out` | `C1_EXIT=0`；5 案 rc=1 / frozen=1 / frames=0 / paths=0 |
| C-1 汇总 | `logs/review-c/c1-evidence/summary.tsv` | 5 行，`frozen_line=18` |
| C-1 进程 | `logs/review-c/c1-process.txt`、`logs/review-c/c1-trace.log` | PID 33088；`exec ... -jar` trace 第 17 行；`java_exit=1` |
| C-2 复跑输出 | `logs/review-c/c2-rerun.out` | `C2_EXIT=0`；Edge 158；id 3319 |
| C-2 结果 | `logs/review-c/c2-evidence/result.json` | `pass=true status=403 frozenCount=1 pageErrors=[]` |
| C-2 DOM | `logs/review-c/c2-evidence/innerText.txt` | 35 字符，五行错误页 |
| C-2 截图 | `logs/review-c/c2-evidence/bob-403.png` | 1280×800 / 15642 B；SHA-256 与施工证据相同 |
| C-2 access log | `logs/review-c/c2-evidence/access-403.txt` | `GET /files/3319 ... 403 613` |
| C-3 复跑输出 | `logs/review-c/c3-rerun.out` | `C3_EXIT=0`；2475 请求；3 归档；19910 行 |
| C-3 独立 grep | `logs/review-c/c3-grep.txt` | 禁词/主密钥/DB 口令均 0；`gzip -t` OK |
| C-3 施工日志备份 | `logs/review-c/c3-before/` | 21014/35365/31900/31667，与审计表 §5.3 一致 |
| 施工 tracked 证据 | `docs/reviews/evidence/P4-cleanup-C/**` | `git diff HEAD` 为空；15 文件 |

> `logs/` 被 `.gitignore` 忽略，上表 `logs/` 证据是复核窗口本地留档，不随仓库提交。
> 若需要可审计的 C-3 证据，建议把脱敏后的 `grep-summary.tsv` + SHA-256 清单入库；
> 不要把原始日志（可能含业务元数据）直接提交。

## 七、遗留、未覆盖与风险

### 7.1 产品默认日志仍会泄漏堆栈/绝对路径（重要遗留）

`tools/logback-c1.xml` 通过 `%ex{0}` + `%replace(...)` 去掉了堆栈帧与 `jar:nested:/D:/...`，
但**产品默认 `src/main/resources/logback-spring.xml` 没有修**。如果部署时漏传
`-Dlogging.config=file:tools/logback-c1.xml`，启动失败仍会写完整堆栈与绝对 jar 路径
（B 证据 129 行；审计表 §六 第 3 条已披露）。本卡禁止改 `src/main`，所以这不是 C-1 的伪称，
但不能被读成“产品默认已经安全”。建议单开产品修复卡，在 P5 前处理。

### 7.2 未覆盖项（与审计表 §六 一致，不写成“已验证”）

1. 容器/OS 日志：`docker logs`、log driver、journald —— 无 Docker engine，未覆盖。
2. Chrome —— 本机无 Chrome，只证明 Edge 158 headless。
3. 产品默认日志的堆栈/路径 —— 见 7.1，产品侧未修。
4. 24 小时滚动/容量浸泡 —— 只做了约 1 分钟 2475 请求的短时高压；`totalSizeCap=4MB` 的长跑未验证。
5. headed / 多视口 / 多浏览器矩阵 —— 只做了 headless 1280×800 单会话。
6. Docker 卷挂载下 `logging.file.name` 的轮转 —— 无 Docker，未测。

### 7.3 `mvn test` 的环境前置

未加载 `target/test-env.sh` 时，`tools\mvn.cmd -q test` 会 79 error；加载后 82/0/0/0。
审计表 §一 step 0 已写，但复核卡的“必跑命令”单独看会误导。建议加一个
`tools/mvn-test.sh`（或 `tools/mvn-test.ps1`）做 preflight：缺 `SFS_MASTER_KEY` 时直接给出
“先 source target/test-env.sh”并 exit 2，而不是让 79 个测试报同一个上下文错误。

### 7.4 C-3 证据的可审计性

`logs/` 被 gitignore，C-3 的原始文件与轮转归档没有入库；审计表只留了数字。本次复核用
“复核前备份 + 复跑”证明数字可复现，但仓库本身不能自证。建议把 `grep-summary.tsv`
（只有文件名/字节/行数/命中数）和归档 SHA-256 入库，原始日志不入库。

### 7.5 C-2 console 的 404

`result.json` 的 `console` 有 404（资源加载）与 403（目标页），`pageErrors=[]`。这不是失败，
但建议在 `c2-browser.js` 中把 404 的 URL 打印出来（大概率是 `/favicon.ico`），避免读者把
“console 有 404”误读成错误页自身缺资源。

### 7.6 C-1 进程证据的环境限制

`ps -W` / `tasklist` / `Get-CimInstance Win32_Process` 在 DSH workspace-write 下被拒；
本次用 `bash -x` 的 `exec` trace + `Get-Process` 的 PID/StartTime 完成证明。若评审要求
父进程链，需在沙箱外复跑一次；这不影响“独立 JVM、非 mvn fork”的结论。

## 八、技术结论

**建议通过。**

理由：

- 审计表 §二 的 12 项在本次独立复跑中全部成立：C-1 五类 key 均 exit 1、冻结消息恰好 1 次、
  0 栈帧/0 路径/0 key；C-2 是 Edge 真实 DOM，innerText、截图、HTML 三重一致，403 可追溯到
  access log；C-3 是宿主机 `logs/sfs.log` 的真实 1MB×3 轮转，4 文件 19910 行，独立 grep 0；
  全量 82/0/0/0；`src/main` 等 0 diff；未发现伪称。
- 三次复跑的关键数字与施工证据一致；C-2 截图/HTML/innerText 的 SHA-256 与施工证据完全相同；
  C-3 施工日志的字节数在复核前与审计表完全一致，复跑后行数完全一致。
- 遗留项（产品默认日志、Docker/Chrome/24h/headed、C-3 证据未入库、mvn env 前置）都已在
  审计表或本报告如实登记，没有把“未覆盖”写成“已验证”。

**结论边界（必须与结论一起读）：**

- 本结论只覆盖审计表 §〇 的口径：C-1 = 部署脚本 + 独立 JVM；C-2 = Edge 158 headless；
  C-3 = 宿主机文件日志。它不是“产品默认日志已安全”，也不是“容器/Chrome/24h 已验证”。
- 本报告不是签字。C 未签不得进 P5；人工签字栏见 §十与审计表 §八。
- 若人工评审把 C-1 的口径改为“产品默认 `logback-spring.xml` 也不得泄漏堆栈/路径”，
  则本卡现有证据不足，应按 ⚠️ 退回补证/另开产品修复卡；按本卡明文范围，判为建议通过。

## 九、建议增加的可靠测试点（≤8 条）

1. **C-1 正控制（valid key 能启动）**：在 `run_c1` 增加 `valid` case，用合法 32 字节 key 启动，
   等 `/health` 200 后优雅退出，断言 exit 0、日志无冻结消息。目的：证明五类失败是 key 校验，
   不是 jar 本身坏了。
2. **C-1 “非 mvn fork”硬断言**：在 `verify-cleanup-c.sh c1` 内保留 `bash -x` trace，断言出现
   `exec ... -jar`、且不出现 `surefire|mvn`；同时断言 C-1 日志无 `Tests run`。这比人工看进程树稳定，
   不依赖 `tasklist`/WMI 权限。
3. **C-1 默认 logback 负控制（characterization test）**：用产品默认 `logback-spring.xml` + 非法 key
   跑一次，断言已知的完整堆栈 + `jar:nested:/...` 仍出现（或断言部署脚本必须显式传
   `-Dlogging.config=file:tools/logback-c1.xml`）。目的：防止未来把“部署层过滤”误读成“产品默认已修”。
4. **C-2 浏览器身份与 DOM 结构断言**：断言 CDP `Browser.getVersion().product` 含 `Edg/`（或
   `Chrome/`），`navigator.userAgent` 含 `Edg/`，`main.error-page h1` 文本为 `403`，
   `page.goto` 的 response.status 为 403，innerText 精确等于五行冻结文本。目的：curl/静态 HTML
   无法伪造通过。
5. **C-2 授权矩阵 + 无存在性 oracle**：bob 打开自己的文件 → 200；bob 打开 alice 的文件 → 403；
   匿名 → 跳登录；不存在的 id → 403 且 body 与“他人文件”完全一致。目的：证明 403 是授权语义，
   不是路由坏了，也不泄漏文件是否存在。
6. **C-3 轮转不变量**：断言恰好 1 个 current + 3 个归档；每个归档 `gzip -t` 通过；解压后大小在
   `(0.9 MiB, 1 MiB + 单条日志]`；`totalSizeCap` 不超过 4 MiB；四个文件行数之和等于请求产生的
   行数。目的：把“出现 3 个 .gz”升级为“轮转策略真的按 1MB×3 工作”。
7. **C-3 canary 脱敏**：在文件名、query、User-Agent 中注入唯一 canary（含 `storageKey`、
   `SFS_MASTER_KEY`、`marker`、`口令` 字样和一个假 key），再跑上传/下载/列表；断言 canary 在
   current 与所有归档中 0 命中。目的：不等“正常流量恰好没打到敏感字段”，而是主动证明过滤生效。
8. **复核 preflight（环境 + 范围）**：新增 `tools/mvn-test.sh` / `.ps1`：检查并加载
   `target/test-env.sh`，缺 key 时 exit 2 并给出明确提示；跑完断言 82/0/0/0；再断言
   `git diff <base> -- src/main db pom.xml docs/10-spec.md docs/20-eval-cases.md docs/00-intent.md docs/uml`
   为空。目的：让“必跑命令”自包含，并把“验证-only 卡不得改产品代码”变成机器检查。

## 十、签字栏（按用户授权代录；签字归属用户）

| 项 | 结论 | 签字人 | 日期 | 备注 |
|---|---|---|---|---|
| C-1 部署脚本 + 5 类非法 key | ☑ 通过　☐ 打回 | Daybreak（授权代录） | 2026-11-27 | 按审计表 §〇 部署层口径 |
| C-2 Edge 真实 DOM | ☑ 通过　☐ 打回 | Daybreak（授权代录） | 2026-11-27 | Edge 158 headless；403 可追溯 |
| C-3 宿主机滚动日志 | ☑ 通过　☐ 打回 | Daybreak（授权代录） | 2026-11-27 | logs/sfs.log 1MB×3；grep 0 |
| 未覆盖项是否接受（§七） | ☑ 接受　☐ 不接受 | Daybreak（授权代录） | 2026-11-27 | 接受 6 项未覆盖；产品默认日志转 P4-cleanup-C-fix |
| 总体 | ☑ 通过　☐ 打回 | Daybreak（授权代录） | 2026-11-27 | 用户 m00234 原话“先签字，然后回去开修复卡吧”；签字归属用户，AI 仅按授权代录 |

> 签字依据：用户 m00234 原话“先签字，然后回去开修复卡吧”。签字归属用户，AI 仅按授权代录。产品默认 logback 遗留转 `P4-cleanup-C-fix`；P5 准入仍按 §八 边界执行。

> 签字已按用户授权代录；P5 准入仍按 §八 的边界与遗留处理。

## 附录：本次复核命令

```bash
# C-1
bash tools/verify-cleanup-c.sh c1

# C-2（DSH workspace-write 下 Edge 会被拒；需 danger-full-access）
bash tools/verify-cleanup-c.sh c2

# C-3
bash tools/verify-cleanup-c.sh c3

# 全量
set -a; . target/test-env.sh; set +a
MSYS_NO_PATHCONV=1 cmd.exe /c "tools\mvn.cmd -q test"

# 范围
git diff 8a010a0 -- src/main db pom.xml \
  docs/10-spec.md docs/20-eval-cases.md docs/00-intent.md docs/uml
```
