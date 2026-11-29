# Skill：Java 安全文件管理系统

> **用途**：给实现者（人或 AI 会话）的"作业指导书"。开工先读本文件，再读 [docs/10-spec.md](../../docs/10-spec.md)。
> **适用阶段**：P3 骨架、P4 五模块、P5 渗透修复、P7 回归。
> **冲突处理**：本文件与 `docs/10-spec.md` 冲突时，以 `10-spec.md` 为准；`10-spec.md` 与 `docs/00-intent.md` 冲突时，以 `00-intent.md` 为准。
> **一句话**：只做 P0 范围；技术栈不换；六条红线违反即拒绝合入。

---

## 1. 目标与范围

### 1.1 目标

实现一个本地可演示的 Web 文件库：**注册/登录 → 上传 → 授权 → 下载 → 审计**，并保证四件事：

1. 不该看的人看不到（对象级授权，403 不泄露存在性）。
2. 看得到的内容在磁盘上是密文（AES-256-GCM）。
3. 被改过一个字节就下不来（GCM tag + SHA-256 下载前校验）。
4. 谁做了什么查得到（审计 5 要素 + 管理员查询）。

### 1.2 范围（只做这些）

| 模块 | 必须实现 | 需求 |
|---|---|---|
| 认证 | 注册、登录、退出、改密、BCrypt、失败限速、会话 | R-01…R-08、R-32 |
| 文件 | 上传、列表、详情、下载、删除、元信息 | R-09…R-17 |
| 授权 | 文件级 VIEW/DOWNLOAD 授权、撤销、过期 | R-18…R-22 |
| 加密 | AES-256-GCM、nonce、SHA-256、密钥注入 | R-23…R-26 |
| 审计 | 7 类事件、脱敏、管理员查询 | R-27、R-33、R-34 |
| 横向 | SQL 绑定、XSS 编码、CSRF、安全头 | R-28…R-31 |

### 1.3 明确不做

分布式存储、对象存储、多因素认证、企业 SSO、在线协同、版本管理、批量操作、公网部署、移动端 App、自研密码算法、密钥托管/HSM。理由见 `docs/00-intent.md` §1.3。

### 1.4 工作方式

- 先规格后代码：任何接口/表字段先改 `10-spec.md`，再改实现与测试。
- 测试先红后绿：P2 骨架现在全红；P4 每个模块让对应用例转绿，不许改测试迁就实现。
- 高风险动作（DDL、密钥、依赖、权限方案）必须人工批准并留痕（`docs/30-ai-log.md`）。

---

## 2. 技术栈（不得擅自更换）

| 层 | 选型 | 版本 / 约束 |
|---|---|---|
| JDK | Eclipse Temurin | **21 LTS**（工程内 `.tools/jdk-21`） |
| 构建 | Apache Maven | **3.9.16**（`./tools/mvn`，仓库 `.m2repo/`） |
| 框架 | Spring Boot | **3.5.16**（`spring-boot-starter-parent` 管理全部版本） |
| Web | Spring MVC | 随 Boot；`spring-boot-starter-web` |
| 安全 | Spring Security | P3 加入 `spring-boot-starter-security`；版本随 Boot |
| 持久层 | MyBatis | `mybatis-spring-boot-starter` 3.x；P3 加入 |
| 数据库 | MySQL | **9.6.0**；库 `secure_file_db`，账号 `sfs_app` |
| 连接池 | HikariCP | Boot 内置；`maximum-pool-size=20` |
| 模板 | Thymeleaf | P3 加入；服务端渲染，默认转义 |
| 测试 | JUnit 5 + MockMvc + Spring Security Test | 随 Boot |
| 日志 | SLF4J + Logback | Boot 内置 |
| 加密 | JDK JCA/JCE | `AES/GCM/NoPadding`、`SHA-256`、`SecureRandom`；不引第三方密码库 |
| 前端 | 原生 HTML/CSS + Thymeleaf | 不引前端框架；不引 CDN |

**禁止**：

- 手写依赖版本号（除父 POM 未管理的明确项，且需批准）。
- 用 Spring Boot 4.x / Spring Security 7 / JPA / Shiro / BouncyCastle / Lombok。
- 用 `start.spring.io` 生成工程（本机不可达）。
- 用 Gradle、Node 构建后端。
- 在 P2 阶段加入 security/thymeleaf/mybatis/mysql-connector-j（P3 才加）。

**P2 已批准依赖（仅此 3 个）**：

```xml
<dependency>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-web</artifactId>
</dependency>
<dependency>
  <groupId>org.springframework.boot</groupId>
  <artifactId>spring-boot-starter-test</artifactId>
  <scope>test</scope>
</dependency>
<dependency>
  <groupId>org.springframework.security</groupId>
  <artifactId>spring-security-test</artifactId>
  <scope>test</scope>
</dependency>
```

---

## 3. 安全红线（违反即拒绝合入）

> 六条红线与 `02-整体工作流程.md` P2 的 skill 模板一一对应。每条后面给出"这样写会被拒绝"的代码片段。

### 红线 1：禁止拼接 SQL；一律参数绑定

**要求**：MyBatis 只用 `#{}`；禁止 `${}`；排序/列名不接受客户端输入；`LIMIT/OFFSET` 也绑定。

**这样写会被拒绝**：

```java
// ❌ 字符串拼接：id 来自路径参数，直接拼进 SQL
String sql = "SELECT * FROM files WHERE id = " + id;
return jdbcTemplate.queryForObject(sql, FileRecord.class);
```

```xml
<!-- ❌ MyBatis 用 ${} 拼用户输入 -->
<select id="findByOwner" resultType="FileRecord">
  SELECT * FROM files WHERE owner_id = ${ownerId}
</select>
```

**正确**：`WHERE id = #{id}`；`ORDER BY created_at DESC, id DESC` 写死在 Mapper 中。

---

### 红线 2：禁止把真实磁盘路径返回给前端，只暴露 storage_key

**要求**：`files` 表只有 `storage_key`；真实路径由存储层解析；响应 DTO 不含 `path`/`absolutePath`/`directory`。

**这样写会被拒绝**：

```java
// ❌ 把绝对路径塞进响应
@GetMapping("/api/files/{id}")
public Map<String, Object> detail(@PathVariable long id) {
    FileRecord f = service.get(id);
    return Map.of("id", f.id(), "path", f.absolutePath());
}
```

```java
// ❌ 用原始文件名拼落盘路径
Path target = storageRoot.resolve(upload.getOriginalFilename());
Files.copy(upload.getInputStream(), target);
```

**正确**：`storage_key = SecureRandom(32).hex()`；`Path target = root.resolve("objects").resolve(key.substring(0,2)).resolve(key.substring(2,4)).resolve(key)`；响应只给 `id/originalName/size/mimeType/uploadedAt/owner`。

---

### 红线 3：密钥只能从环境变量读取，禁止写入代码/配置/仓库

**要求**：只读 `SFS_MASTER_KEY`；缺失/非法启动失败；不写 `application.yml`、常量、测试资源、SQL、日志。

**这样写会被拒绝**：

```yaml
# ❌ 把主密钥写进配置文件
sfs:
  master-key: <把密钥写在这里>
```

```java
// ❌ 源码常量里的固定密钥
private static final byte[] KEY = "0123456789abcdef0123456789abcdef".getBytes(StandardCharsets.UTF_8);
```

```java
// ❌ 把密钥打进日志
log.info("loaded master key = {}", Base64.getEncoder().encodeToString(keyBytes));
```

**正确**：

```java
String env = System.getenv("SFS_MASTER_KEY");
if (env == null || env.isBlank()) {
    throw new IllegalStateException("SFS_MASTER_KEY is missing or invalid: expected Base64-encoded 32 bytes");
}
byte[] key = Base64.getDecoder().decode(env);
if (key.length != 32) {
    throw new IllegalStateException("SFS_MASTER_KEY is missing or invalid: expected Base64-encoded 32 bytes");
}
```

> 注意：错误信息只写"缺失/非法"，不写值、不写前后缀。测试密钥由测试代码运行时生成，不提交。

---

### 红线 4：每次加密必须生成新的随机 nonce，禁止复用

**要求**：96 位 nonce，每次加密 `SecureRandom.nextBytes(new byte[12])`；不与明文/文件名/用户/时间戳关联；随密文保存。

**这样写会被拒绝**：

```java
// ❌ 固定 nonce（或 static IV）
private static final byte[] NONCE = new byte[12];

Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
cipher.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, NONCE));
```

```java
// ❌ 用计数器/时间戳当 nonce（可预测、可复用）
byte[] nonce = ByteBuffer.allocate(12).putLong(System.currentTimeMillis()).array();
```

**正确**：

```java
byte[] nonce = new byte[12];
secureRandom.nextBytes(nonce);                     // 每次加密都新生成
Cipher cipher = Cipher.getInstance("AES/GCM/NoPadding");
cipher.init(Cipher.ENCRYPT_MODE, new SecretKeySpec(key, "AES"),
            new GCMParameterSpec(128, nonce));     // 128 位 tag
cipher.updateAAD("SFSv1".getBytes(StandardCharsets.US_ASCII));
// 落盘：nonce || ciphertext || tag
```

> 严格按 `10-spec.md` §4.1 的 AAD=`SFSv1` 与格式；不要把 nonce 写进日志。

---

### 红线 5：所有权限判断必须在 service 层，禁止只在前端隐藏按钮

**要求**：Controller 不直接信任请求体里的 `ownerId`/`userId`；service 用会话用户 + 路径 id + DB 行判定；拒绝统一 403 响应体。

**这样写会被拒绝**：

```html
<!-- ❌ 只在前端隐藏删除按钮 -->
<button th:if="${file.owner == #authentication.name}" onclick="deleteFile()">删除</button>
```

```java
// ❌ Controller 收到 ownerId 就当真；没有服务端判定
@DeleteMapping("/api/files/{id}")
public void delete(@PathVariable long id, @RequestParam long ownerId) {
    fileService.delete(id, ownerId);
}
```

```java
// ❌ 用 404/403 差异泄露文件是否存在
if (file == null) throw new NotFoundException();
if (!file.ownerId().equals(currentUserId)) throw new ForbiddenException();
```

**正确**：

```java
// service 层统一判定；不存在与无权走同一个异常
public void authorizeFile(long currentUserId, long fileId, Action action) {
    FileRecord file = fileMapper.findById(fileId);       // 可能 null
    if (file == null || !canAccess(currentUserId, file, action)) {
        throw new FileNotAccessibleException();          // -> 403 统一正文
    }
}
```

> 例外：所有者访问自己**已删除**的文件返回 404；其余"无权/不存在"一律 403 且正文逐字节一致。

---

### 红线 6：日志禁止出现口令、Token、密钥、文件内容

**要求**：审计只写白名单列；应用日志不打印请求体/Cookie/Authorization/文件正文；错误页无堆栈。

**这样写会被拒绝**：

```java
// ❌ 把登录请求体（含明文口令）打进日志
log.info("login request = {}", objectMapper.writeValueAsString(request));
```

```java
// ❌ 异常页把堆栈和 SQL 返回给用户
@ExceptionHandler(Exception.class)
public String handle(Exception e) {
    return e.getMessage() + "\n" + Arrays.toString(e.getStackTrace());
}
```

```java
// ❌ 审计里塞自由文本（可能含文件名/路径/口令）
auditMapper.insert(actor, action, resource, request.getParameterMap().toString(), result);
```

**正确**：

```java
// 只写白名单字段；原因用枚举常量
auditWriter.write(AuditEvent.builder()
    .actorName(currentUsername)
    .action(AuditAction.LOGIN_FAILURE)
    .resourceType(ResourceType.SESSION)
    .result(AuditResult.FAILURE)
    .reasonCode(ReasonCode.BAD_CREDENTIALS)
    .sourceIp(request.getRemoteAddr())
    .userAgent(truncateAndStripCrLf(request.getHeader("User-Agent"), 255))
    .build());
```

```java
// 统一错误体：无堆栈、无路径、无 SQL
@ExceptionHandler(FileNotAccessibleException.class)
@ResponseStatus(HttpStatus.FORBIDDEN)
public ErrorBody handleFileDenied() {
    return new ErrorBody("FORBIDDEN", "文件不存在或无权访问");
}
```

---

## 4. 目录规范

### 4.1 源码目录

```text
src/main/java/com/sfs/
├── SfsApplication.java          # 唯一主类；P2 保持 ≤10 行
├── config/                      # SecurityConfig, WebConfig, JacksonConfig
├── controller/                  # AuthController, FileController, PermissionController, AdminController
├── service/                     # AuthService, FileService, PermissionService, AuditService
├── mapper/                      # MyBatis Mapper 接口（只放 SQL 映射）
├── entity/                      # User, FileRecord, FilePermission, AuditLog
├── dto/                         # 请求/响应；禁止直接返回 entity
├── security/                    # 会话、CSRF、限速、UserDetails
├── crypto/                      # AesGcmCipher, MasterKeyProvider, Sha256
├── storage/                     # StorageService, ContentTypeDetector, SafeFileName
└── audit/                       # AuditWriter, Masking
```

```text
src/main/resources/
├── application.yml              # 配置（不含任何密钥/口令字面量）
├── templates/                   # Thymeleaf 页面（P4）
├── static/                      # 静态资源（无敏感内容）
└── mapper/                      # MyBatis XML（P3/P4）

src/test/java/com/sfs/
├── acceptance/                  # P2 五类验收测试（HTTP/磁盘行为）
└── unit/                        # P4 单元测试（加密、授权、脱敏）
```

### 4.2 命名与依赖

| 规则 | 说明 |
|---|---|
| 包名 | `com.sfs.<layer>`；层内按模块再分 |
| 类名 | 名词；Controller/Service/Mapper/Repository 后缀明确 |
| 依赖方向 | 页面 → 接口 → 服务 → 数据；`controller` 不得直接依赖 `mapper` |
| 跨层 | `storage`/`crypto` 不依赖 Web；`audit` 可被 service 调用，不反向依赖 controller |
| DTO | 请求/响应对象与 entity 分离；不把 `password_hash` 放 DTO |
| 测试 | 只断言 HTTP 状态/正文/响应头/磁盘文件；不断言内部类名、方法名、字段名 |

### 4.3 禁止的目录/文件

- 禁止把存储根放在 `src/main/resources/static`、`public`、`webapp` 下。
- 禁止提交 `storage/`、`logs/`、`target/`、`.tools/`、`.m2repo/`、`.env`、真实密钥/口令文件。
- 禁止在仓库根新增 `*.docx`/`*.xlsx`（现有交付模板除外，不得修改）。

---

## 5. 验收命令

> 一律用工程内包装脚本，避免系统 JDK 24 / JRE 8 干扰。

### 5.1 编译与测试

```bash
# 编译（P2 起必须 BUILD SUCCESS）
./tools/mvn -q -DskipTests compile

# 全部测试
./tools/mvn -q test

# 只跑验收测试
./tools/mvn -q -Dtest='com.sfs.acceptance.*Test' test
```

**判定**：

- P2：编译成功；测试实际运行；**失败数 = 骨架 @Test 总数**（接口未实现，404/401 是预期）。编译错不算通过。
- P4：对应用例转绿；不允许删除/跳过测试来"通过"。
- 失败时先看 `target/surefire-reports/`；把报错原文记入 `docs/30-ai-log.md`，不要只写"失败了"。

### 5.2 密钥/口令字面量检查

```bash
# 仓库与文档中不应出现密钥/口令字面量（人工确认输出）
grep -rnE "AES-?256-?KEY|password\s*=\s*[\"']" docs/ src/ || echo "OK: no literal"
git grep -nE "SFS_MASTER_KEY\s*=|master-key\s*:" -- . ':!docs/10-spec.md' || echo "OK: no key assignment"
```

- 允许出现的是**变量名/配置键名**（如 `SFS_MASTER_KEY`），不是值。
- 测试口令必须运行时生成；不得提交真实账号口令。

### 5.3 DDL 一致性

```bash
# 1) 确认 db/V1 头部三要素
head -40 db/V1__create_core_tables.sql

# 2) 抽取 10-spec §2.2 的 CREATE TABLE 与 db/V1 对比（去注释/空白后 diff）
#    期望 0 差异；列名、类型、NULL、默认值、CHECK、UNIQUE、FK、索引、引擎、字符集逐项一致
```

### 5.4 启动与冒烟（P3 起）

```bash
# 需先注入 SFS_MASTER_KEY 与数据库环境变量（由用户执行）
./tools/mvn spring-boot:run
curl -i http://localhost:8080/health          # 期望 200
curl -i http://localhost:8080/api/files       # 期望 401
```

### 5.5 提交前检查

```bash
git status --short
git diff --stat
./tools/mvn -q test
```

- 不提交 `target/`、`storage/`、`logs/`、真实密钥、真实口令。
- 提交信息用 Conventional Commits：`docs:`/`test:`/`feat:`/`fix:`/`chore:`。

---

## 6. 反例（这样写会被拒绝）

> 这里放"完整片段级"反例，便于 Code Review 直接对照。§3 已给出每条红线的短反例，本节补充组合场景。

### 6.1 反例：把授权判断放在 Controller，且信任请求体

```java
// ❌ 拒绝合入
@PostMapping("/api/files/{id}/permissions")
public Permission grant(@PathVariable long id,
                        @RequestBody GrantRequest req,
                        @RequestParam long requesterId) {
    // requesterId 是客户端自报的；没有从会话取当前用户
    if (requesterId != fileService.ownerOf(id)) {
        return null;
    }
    return permissionService.grant(id, req.granteeId(), req.permission());
}
```

**为什么拒绝**：身份可伪造；授权判定不在 service；返回 `null` 会变成 200 空响应，破坏错误码契约。
**正确**：从 `Authentication`/会话取当前用户；`permissionService.grant(currentUser, fileId, ...)` 内部判定所有者/ADMIN；拒绝抛统一异常 → 403。

### 6.2 反例：用 404/403 差异泄露文件是否存在

```java
// ❌ 拒绝合入
FileRecord file = fileMapper.findById(id);
if (file == null) {
    throw new ResponseStatusException(HttpStatus.NOT_FOUND);
}
if (!file.ownerId().equals(currentUserId)) {
    throw new ResponseStatusException(HttpStatus.FORBIDDEN);
}
```

**为什么拒绝**：攻击者遍历 id，404 表示不存在、403 表示存在但无权，文件存在性被枚举（S-05）。
**正确**：不存在与无权都抛 `FileNotAccessibleException` → 403 `{"code":"FORBIDDEN","message":"文件不存在或无权访问"}`；只有所有者访问自己已删除文件才 404。

### 6.3 反例：先输出明文再校验摘要

```java
// ❌ 拒绝合入：响应已开始写出，摘要失败时无法收回
response.setContentType(file.mimeType());
try (OutputStream out = response.getOutputStream();
     CipherInputStream in = crypto.decrypt(objectStream)) {
    in.transferTo(out);
}
if (!sha256Hex.equals(file.sha256())) {
    throw new IntegrityException();
}
```

**为什么拒绝**：篡改内容已经发给客户端，S-08 失败。
**正确**：解密到内存 → GCM tag → SHA-256 常量时间比较 → 长度校验 → 全部通过后写响应。

### 6.4 反例：把明文写入临时文件再加密

```java
// ❌ 拒绝合入：磁盘出现明文，S-07 直接失败
Path plain = Files.createTempFile("upload-", ".tmp");
upload.transferTo(plain);
byte[] plainBytes = Files.readAllBytes(plain);
byte[] cipher = crypto.encrypt(plainBytes);
Files.write(objectPath, cipher);
Files.delete(plain);
```

**为什么拒绝**：崩溃/断电/并发时明文残留；临时目录也可能被读取。
**正确**：流式读取 multipart → 同时 SHA-256 与 AES-GCM 加密 → 临时文件从第一字节就是密文 → 原子移动。

### 6.5 反例：用固定 IV / 复用 nonce

```java
// ❌ 拒绝合入
private static final byte[] IV = new byte[12]; // 全 0
Cipher c = Cipher.getInstance("AES/GCM/NoPadding");
c.init(Cipher.ENCRYPT_MODE, key, new GCMParameterSpec(128, IV));
```

**为什么拒绝**：GCM 下 nonce 复用会泄露密钥流，密文可被恢复/伪造（R-24、S-07）。
**正确**：每次 `SecureRandom.nextBytes(new byte[12])`；nonce 随密文保存；1000 次加密去重后 1000 个。

### 6.6 反例：把异常堆栈和 SQL 返回给用户

```java
// ❌ 拒绝合入
@ExceptionHandler(Exception.class)
public ResponseEntity<String> handle(Exception e) {
    return ResponseEntity.status(500).body(e.toString() + "\n" + e.getStackTrace());
}
```

**为什么拒绝**：泄露类名、SQL、路径、依赖版本；错误页必须无堆栈（R-27、R-31、S-13）。
**正确**：统一 `{"code":"INTERNAL_ERROR","message":"服务器内部错误"}`；堆栈只进服务端日志，且日志不含敏感值。

---

### 附：提交前 10 秒自检

- [ ] 这次改动是否先改了 `10-spec.md` / 用例，再改代码？
- [ ] 有没有出现字符串拼 SQL、`${}`、客户端自报身份？
- [ ] 有没有把路径/密钥/口令/Token/文件正文写进响应或日志？
- [ ] 每次加密是否新 nonce？下载是否先校验后输出？
- [ ] 非所有者的"无权/不存在"是否同为 403 且正文一致？
- [ ] 测试是否只断言 HTTP/磁盘行为，且没有为了让测试绿而放宽断言？
- [ ] `./tools/mvn -q test` 结果是否与预期一致（P2 全红 / P4 对应绿）？
- [ ] `git status` 是否只包含本次允许改动的文件？
