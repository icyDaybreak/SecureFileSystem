# Java 安全文件管理系统 · 技术规格（P2 施工图）

> **版本**：v1.0（P2 冻结稿）　**日期**：2026-11-23
> **上游**：[00-intent.md](00-intent.md)（G1–G3 / R-01…R-34 / NFR-01…08 / S-01…S-13 / §7.5 403 口径）
> **下游**：`db/V1__create_core_tables.sql`、`docs/20-eval-cases.md`、`.ai/skills/java-secure-file-system.md`、`src/test/**`、P3/P4 实现
> **定位**：这是"施工图 + 接口合同 + 验收参数"。实现者不需要再猜任何路径、表字段、错误码或加密格式。
> **冻结规则**：本文件中的数字（10 MB / 20 条每页 / 5 次 / 5 分钟 / 30 分钟 / 1000 次 / 20 会话）与 `00-intent.md` 逐项一致；改任一数字必须先改 intent，再改本文件、SQL、用例与测试。

---

## 0. 怎么读这份规格

### 0.1 五句话版本

1. **4 张表**：`users`（账号与 BCrypt）、`files`（元信息 + `storage_key`）、`file_permissions`（文件级授权）、`audit_logs`（只追加审计）。
2. **所有文件接口先做"当前用户 × 目标文件 × 当前动作"服务端判定**；非所有者的"无权"与"不存在"统一 **403 + 同一响应体**。
3. **文件以 AES-256-GCM 加密落盘**，格式固定为 `nonce(12) || ciphertext(N) || tag(16)`；密钥只从 `SFS_MASTER_KEY` 环境变量读。
4. **下载前**先解密到内存并校验 SHA-256，校验失败返回 **409 且 0 字节正文**，同时写审计。
5. **测试先红**：P2 只放接口契约与测试骨架，业务代码在 P3/P4；现在跑测试应全部失败，而不是编译失败。

### 0.2 数字冻结表

| 项目 | 冻结值 | 出处 / 用途 |
|---|---|---|
| 单文件上限 | **10 MB = 10,485,760 字节**；10 MB + 1 字节拒绝 | R-09；`files.size_bytes` CHECK；multipart 配置 |
| 文件列表分页 | **20 条/页**，按上传时间倒序（`created_at DESC, id DESC`） | R-12；`GET /api/files` |
| 登录失败锁定 | 连续 **5 次**失败 → 锁定 **5 分钟（300 秒）**；第 6 次起 429 | R-04；`users.failed_attempts/locked_until` |
| 会话空闲超时 | **30 分钟（1800 秒）** | R-32；`server.servlet.session.timeout` |
| nonce 唯一性样本 | 同一主密钥加密 **1000 次**，nonce 去重后仍为 1000 个 | R-24；TC-R24 |
| 并发会话 | **20 个并发会话** = 5 上传 + 5 下载 + 10 浏览，持续 **10 分钟** | NFR-01；§7 |
| BCrypt cost | **10** | NFR-02 / R-03；`$2a$10$…` |
| 口令长度 | **8–72 字节（UTF-8）**，至少 1 个字母 + 1 个数字 | R-01；上限 72 防止 BCrypt 静默截断 |
| 用户名 | **4–32 字符**，`^[A-Za-z0-9_.-]{4,32}$`，服务端转小写后唯一 | R-01；`users.username` |
| 审计批量验收 | 20 次操作 → 20 条记录，5 项要素齐全 | R-33；S-10 |
| 审计查询分页 | 默认 20 条/页，允许 1–100 | R-34 |
| 响应时间 | 列表 p95 ≤ 800 ms；登录 p95 ≤ 1000 ms；10 MB 下载 p95 ≤ 5 s | NFR-02 |
| 容量 | 1000 账户 / 5000 文件元信息时列表 p95 ≤ 1000 ms | NFR-03 |

### 0.3 术语

| 术语 | 含义 |
|---|---|
| 所有者 | `files.owner_id` 指向的账户 |
| 接收者 | `file_permissions.grantee_id` 指向的账户；不是独立角色 |
| 有效授权 | `revoked_at IS NULL` 且（`expires_at IS NULL` 或 `expires_at > now`） |
| `storage_key` | 服务端随机生成的 32 字节十六进制串（64 字符），**不是磁盘路径** |
| 逻辑删除 | 本项目**不使用**；删除即物理删除元信息与对象，见 §3.6.5 |
| 主密钥 | `SFS_MASTER_KEY` 环境变量中的 Base64 编码 32 字节密钥 |

---

## 1. 不变量与范围

### 1.1 必须始终成立的不变量（实现时逐条自检）

| # | 不变量 | 违反后果 |
|---|---|---|
| I-1 | 身份只来自服务端会话；不接受请求体、Header、URL 中的"我是谁" | 直接越权 |
| I-2 | 每个文件动作在 service 层判定"当前用户 × 文件 × 动作"；前端隐藏按钮不算控制 | 越权 |
| I-3 | 非所有者对文件的无权与不存在：**403，响应体逐字节一致** | 文件存在性枚举 |
| I-4 | 所有文件内容落盘前加密；磁盘上不存在明文文件或明文临时文件 | S-07 失败 |
| I-5 | 主密钥只存在于进程内存；仓库 / 配置 / 日志 / 数据库 0 处 | S-13 失败 |
| I-6 | 每次加密新 nonce；nonce 随密文保存；禁止计数器或固定 nonce | 密钥流复用，密文可破 |
| I-7 | 下载返回任何明文字节前，必须先通过 GCM tag 与 SHA-256 校验 | 篡改内容外泄 |
| I-8 | 审计只 INSERT/SELECT；不提供 UPDATE/DELETE 接口 | 审计可被抹除 |
| I-9 | 所有 SQL 使用参数绑定；动态标识符只走服务端白名单 | S-02 失败 |
| I-10 | 所有错误响应无堆栈、无 SQL、无路径、无密钥、无口令、无 Token | S-13 失败 |

### 1.2 本阶段范围

- **做**：表结构、接口契约、加密格式、审计字段、权限矩阵、NFR-01 可执行参数、测试骨架（红）。
- **不做**：Spring Security 配置、MyBatis Mapper、控制器、Thymeleaf 页面、`SFS_MASTER_KEY` 生成、真实 DDL 执行。这些属于 P3/P4。
- **依赖**：P2 只加 `spring-boot-starter-web`、`spring-boot-starter-test`（test）、`spring-security-test`（test）；版本全部由 `spring-boot-starter-parent 3.5.16` 管理。security / thymeleaf / mybatis / mysql-connector-j 在 P3 加入。

---

## 2. 数据模型

### 2.1 ER 关系

```sql
users 1 ──── * files            (files.owner_id)
users 1 ──── * file_permissions (file_permissions.grantee_id / granted_by)
files 1 ──── * file_permissions (file_permissions.file_id, ON DELETE CASCADE)
users 1 ──── * audit_logs       (audit_logs.actor_id, ON DELETE SET NULL)
```

### 2.2 DDL（与 `db/V1__create_core_tables.sql` 的 CREATE TABLE 部分逐字段一致）

```sql
SET NAMES utf8mb4;

CREATE TABLE users (
  id              BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  username        VARCHAR(32)     NOT NULL,
  password_hash   CHAR(60)        NOT NULL,
  role            ENUM('USER','ADMIN') NOT NULL DEFAULT 'USER',
  status          ENUM('ACTIVE','DISABLED') NOT NULL DEFAULT 'ACTIVE',
  failed_attempts INT UNSIGNED    NOT NULL DEFAULT 0,
  locked_until    DATETIME(3)     NULL,
  created_at      DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at      DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
                                  ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY uk_users_username (username),
  CONSTRAINT ck_users_username_len
    CHECK (CHAR_LENGTH(username) BETWEEN 4 AND 32),
  CONSTRAINT ck_users_password_hash_len
    CHECK (CHAR_LENGTH(password_hash) = 60),
  CONSTRAINT ck_users_password_hash_bcrypt
    CHECK (password_hash LIKE '$2a$%' OR password_hash LIKE '$2b$%'
           OR password_hash LIKE '$2y$%')
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE files (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  owner_id      BIGINT UNSIGNED NOT NULL,
  original_name VARCHAR(255)    NOT NULL,
  storage_key   CHAR(64)        NOT NULL,
  size_bytes    BIGINT UNSIGNED NOT NULL,
  mime_type     VARCHAR(100)    NOT NULL,
  sha256        CHAR(64)        NOT NULL,
  nonce         BINARY(12)      NOT NULL,
  created_at    DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY uk_files_storage_key (storage_key),
  KEY idx_files_owner_created (owner_id, created_at DESC, id DESC),
  KEY idx_files_sha256 (sha256),
  CONSTRAINT fk_files_owner
    FOREIGN KEY (owner_id) REFERENCES users (id) ON DELETE RESTRICT,
  CONSTRAINT ck_files_size
    CHECK (size_bytes BETWEEN 1 AND 10485760),
  CONSTRAINT ck_files_storage_key
    CHECK (storage_key REGEXP '^[0-9a-f]{64}$'),
  CONSTRAINT ck_files_sha256
    CHECK (sha256 REGEXP '^[0-9a-f]{64}$'),
  CONSTRAINT ck_files_original_name_len
    CHECK (CHAR_LENGTH(original_name) BETWEEN 1 AND 255)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE file_permissions (
  id          BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  file_id     BIGINT UNSIGNED NOT NULL,
  grantee_id  BIGINT UNSIGNED NOT NULL,
  granted_by  BIGINT UNSIGNED NOT NULL,
  permission  ENUM('VIEW','DOWNLOAD') NOT NULL,
  expires_at  DATETIME(3)     NULL,
  revoked_at  DATETIME(3)     NULL,
  created_at  DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  updated_at  DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3)
                              ON UPDATE CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  UNIQUE KEY uk_file_permissions_file_grantee (file_id, grantee_id),
  KEY idx_file_permissions_grantee (grantee_id, revoked_at, expires_at),
  CONSTRAINT fk_fp_file
    FOREIGN KEY (file_id) REFERENCES files (id) ON DELETE CASCADE,
  CONSTRAINT fk_fp_grantee
    FOREIGN KEY (grantee_id) REFERENCES users (id) ON DELETE RESTRICT,
  CONSTRAINT fk_fp_granted_by
    FOREIGN KEY (granted_by) REFERENCES users (id) ON DELETE RESTRICT
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;

CREATE TABLE audit_logs (
  id            BIGINT UNSIGNED NOT NULL AUTO_INCREMENT,
  actor_id      BIGINT UNSIGNED NULL,
  actor_name    VARCHAR(32)     NOT NULL,
  action        ENUM(
                  'LOGIN_SUCCESS','LOGIN_FAILURE','LOGIN_LOCKED','LOGOUT',
                  'PASSWORD_CHANGE','USER_STATUS_CHANGE','FILE_UPLOAD',
                  'FILE_DOWNLOAD','FILE_DELETE','PERMISSION_GRANT',
                  'PERMISSION_REVOKE','ACCESS_DENIED','INTEGRITY_FAILURE',
                  'AUDIT_QUERY'
                ) NOT NULL,
  resource_type ENUM('USER','FILE','PERMISSION','AUDIT_LOG','SESSION') NOT NULL,
  resource_id   VARCHAR(64)     NULL,
  result        ENUM('SUCCESS','FAILURE','DENIED') NOT NULL,
  source_ip     VARCHAR(45)     NOT NULL,
  user_agent    VARCHAR(255)    NULL,
  reason_code   VARCHAR(32)     NULL,
  created_at    DATETIME(3)     NOT NULL DEFAULT CURRENT_TIMESTAMP(3),
  PRIMARY KEY (id),
  KEY idx_audit_created (created_at DESC, id DESC),
  KEY idx_audit_actor_created (actor_id, created_at DESC),
  KEY idx_audit_action_created (action, created_at DESC),
  KEY idx_audit_resource (resource_type, resource_id),
  CONSTRAINT fk_audit_actor
    FOREIGN KEY (actor_id) REFERENCES users (id) ON DELETE SET NULL,
  CONSTRAINT ck_audit_actor_name_len
    CHECK (CHAR_LENGTH(actor_name) BETWEEN 1 AND 32),
  CONSTRAINT ck_audit_source_ip_len
    CHECK (CHAR_LENGTH(source_ip) BETWEEN 1 AND 45)
) ENGINE=InnoDB DEFAULT CHARSET=utf8mb4 COLLATE=utf8mb4_0900_ai_ci;
```

### 2.3 字段字典与约束理由

#### 2.3.1 `users`

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| `id` | BIGINT UNSIGNED | PK, AI | 内部主键；对外可暴露，不用于鉴权 |
| `username` | VARCHAR(32) | NOT NULL, UNIQUE | 服务端先 `trim` + 转小写，再按 `^[a-z0-9_.-]{4,32}$` 校验；唯一性由 CI 排序规则兜底 |
| `password_hash` | CHAR(60) | NOT NULL, CHECK 长度 + BCrypt 前缀 | 只存 BCrypt；cost=10；任何位置不存明文/可逆密文 |
| `role` | ENUM | NOT NULL DEFAULT 'USER' | 仅 `USER` / `ADMIN` 两角色 |
| `status` | ENUM | NOT NULL DEFAULT 'ACTIVE' | `DISABLED` 在下一次请求生效 |
| `failed_attempts` | INT UNSIGNED | NOT NULL DEFAULT 0 | 连续失败次数；成功登录清零 |
| `locked_until` | DATETIME(3) | NULL | 锁定截止；NULL 或早于 now 表示未锁 |
| `created_at` / `updated_at` | DATETIME(3) | 默认/自动更新 | 审计与排障 |

#### 2.3.2 `files`

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| `id` | BIGINT UNSIGNED | PK, AI | 文件编号；非所有者访问时该编号不泄露存在性 |
| `owner_id` | BIGINT UNSIGNED | FK users(id) RESTRICT | 所有者；删除账户前必须先处理文件（本项目不提供删账户） |
| `original_name` | VARCHAR(255) | NOT NULL, CHECK 长度 | 原始文件名，仅作元信息；落盘不使用 |
| `storage_key` | CHAR(64) | NOT NULL, UNIQUE, CHECK `^[0-9a-f]{64}$` | 32 字节 `SecureRandom` 的十六进制；逻辑键，不是路径 |
| `size_bytes` | BIGINT UNSIGNED | CHECK 1..10485760 | 明文大小；10 MB 整通过 |
| `mime_type` | VARCHAR(100) | NOT NULL | 服务端按内容识别，不信任客户端 `Content-Type` |
| `sha256` | CHAR(64) | NOT NULL, CHECK `^[0-9a-f]{64}$` | 明文 SHA-256；下载前校验 |
| `nonce` | BINARY(12) | NOT NULL | 该文件加密所用 96 位 nonce；与密文头部一致 |
| `created_at` | DATETIME(3) | 默认 | 列表倒序键 |

> `files` 表**没有** `path`、`absolute_path`、`directory` 等列；真实路径由存储层用 `storage_key` 推导，且不返回给前端。

#### 2.3.3 `file_permissions`

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| `id` | BIGINT UNSIGNED | PK, AI | 授权记录编号 |
| `file_id` | BIGINT UNSIGNED | FK files(id) CASCADE | 文件删除时授权级联删除 |
| `grantee_id` | BIGINT UNSIGNED | FK users(id) RESTRICT | 接收者；必须是存在且 `ACTIVE` 的账户 |
| `granted_by` | BIGINT UNSIGNED | FK users(id) RESTRICT | 授权人；所有者或 ADMIN |
| `permission` | ENUM('VIEW','DOWNLOAD') | NOT NULL | `DOWNLOAD` 蕴含 `VIEW`；`VIEW` 不能下载 |
| `expires_at` | DATETIME(3) | NULL | NULL = 一直有效到撤销；过期即无效 |
| `revoked_at` | DATETIME(3) | NULL | 非 NULL = 已撤销；撤销后下一次访问即拒绝 |
| `created_at` / `updated_at` | DATETIME(3) | 默认/自动更新 | 审计排障 |

唯一键 `(file_id, grantee_id)`：同一文件对同一接收者只有一条记录；重复授权 = 更新该行（清空 `revoked_at`、更新 `permission`/`expires_at`）。

#### 2.3.4 `audit_logs`

| 字段 | 类型 | 约束 | 说明 |
|---|---|---|---|
| `id` | BIGINT UNSIGNED | PK, AI | 记录编号 |
| `actor_id` | BIGINT UNSIGNED | NULL, FK users(id) SET NULL | 已认证操作者；匿名/不存在用户为 NULL |
| `actor_name` | VARCHAR(32) | NOT NULL, CHECK 长度 | 已认证用户名，或登录时**提交的**用户名（小写、去控制字符） |
| `action` | ENUM | NOT NULL | 动作白名单，见 §5.1 |
| `resource_type` | ENUM | NOT NULL | `USER` / `FILE` / `PERMISSION` / `AUDIT_LOG` / `SESSION` |
| `resource_id` | VARCHAR(64) | NULL | 文件 id / 用户 id / 授权 id / 审计查询无具体资源时为 NULL |
| `result` | ENUM | NOT NULL | `SUCCESS` / `FAILURE` / `DENIED` |
| `source_ip` | VARCHAR(45) | NOT NULL | `request.getRemoteAddr()`，不信任 `X-Forwarded-For` |
| `user_agent` | VARCHAR(255) | NULL | 截断到 255，去除 CR/LF |
| `reason_code` | VARCHAR(32) | NULL | 机器可读原因白名单，见 §5.5；不含自由文本 |
| `created_at` | DATETIME(3) | 默认 | 事件时间 |

### 2.4 索引与查询

| 查询 | 索引 | SQL 形态 |
|---|---|---|
| 文件列表（本人 + 被授权，倒序，分页） | `idx_files_owner_created`；`idx_file_permissions_grantee` | `WHERE owner_id=?` 或 `EXISTS (SELECT 1 FROM file_permissions ...)`，`ORDER BY created_at DESC, id DESC LIMIT ? OFFSET ?` |
| 文件详情/下载 | PK `id` | `WHERE id=?` |
| 授权判定 | `uk_file_permissions_file_grantee` | `WHERE file_id=? AND grantee_id=?` |
| 审计按时间/人/动作 | `idx_audit_created` / `idx_audit_actor_created` / `idx_audit_action_created` | 参数绑定 + 固定排序 |
| 审计按资源 | `idx_audit_resource` | `WHERE resource_type=? AND resource_id=?` |

### 2.5 迁移规则

遵循 [db/README.md](../db/README.md) R1–R5：

1. `db/00-init.sql` 已执行，**永不修改**。
2. 新表/改表只新增 `Vn__动作描述.sql`，编号连续，不跳号。
3. 已执行的 `Vn` 不许改；要改就再开一个 `Vn`。
4. 每个 `Vn` 头部写：用途 / 执行命令 / **回滚 SQL**。
5. 口令、密钥一律不进 `db/`；`SFS_MASTER_KEY`、`SPRING_DATASOURCE_PASSWORD` 走环境变量。

---

## 3. 接口规格

### 3.1 通用约定

| 项 | 规定 |
|---|---|
| Base path | 页面：`/`；JSON API：`/api`；管理 API：`/api/admin` |
| 请求/响应 | JSON 用 `application/json;charset=UTF-8`；上传用 `multipart/form-data`；下载用 `application/octet-stream` 或检测到的 MIME |
| 认证 | `JSESSIONID` 会话 Cookie；API 未登录返回 401，页面未登录 302 到 `/login` |
| CSRF | 所有 `POST/PUT/PATCH/DELETE` 必须带 `X-CSRF-TOKEN` 或 `_csrf`；失败 403 |
| 幂等 | GET/HEAD 无副作用；PUT/PATCH/DELETE 幂等（重复删除返回 404 或 204 按 §3.6.5） |
| 分页 | 文件列表固定 20 条/页；`page` 从 0 开始；`size` 仅允许缺省或 20 |
| 排序 | 服务端固定 `created_at DESC, id DESC`；不接受客户端排序字段/方向 |
| 时间 | ISO-8601 带偏移，毫秒精度，例如 `2026-11-23T21:00:00.123+08:00` |
| 错误正文 | 仅 `code` + `message` 两个字段；无 `timestamp`、`path`、`trace`、`exception`、`sql` |
| 响应头 | 所有响应带 `X-Content-Type-Options: nosniff`；认证响应带 `Cache-Control: no-store` |

### 3.2 错误响应格式与错误码

**统一格式（逐字节稳定，字段顺序固定）**：

```json
{"code":"CODE","message":"MESSAGE"}
```

- 不包含时间戳、路径、请求 ID、堆栈、SQL、文件 id。
- `Content-Type: application/json;charset=UTF-8`。
- 同一场景的 `code` 与 `message` 必须完全一致；禁止为"调试方便"追加字段。

**错误码目录**：

| HTTP | `code` | `message`（精确） | 触发场景 |
|---|---|---|---|
| 400 | `VALIDATION_ERROR` | 见 §3.2.1 的具体文案 | 注册/登录/上传/授权参数不合法 |
| 401 | `UNAUTHENTICATED` | `未登录或会话已失效` | 无会话、会话过期、已退出、账户被禁用后的下一次请求 |
| 401 | `AUTHENTICATION_FAILED` | `用户名或口令错误` | 登录失败（账户不存在与口令错误**同一响应**） |
| 403 | `FORBIDDEN` | `拒绝访问` | 角色不足、CSRF 失败、非文件资源的管理端拒绝、已登录访问非 API 未知路由（默认拒绝） |
| 403 | `FORBIDDEN` | `文件不存在或无权访问` | **文件级**：非所有者且无有效授权；文件不存在也返回这一条 |
| 404 | `NOT_FOUND` | `资源不存在` | 所有者访问自己已删除的文件；API 未知路由（`/api/**` 无匹配处理器） |
| 409 | `INTEGRITY_FAILURE` | `文件完整性校验失败` | 解密失败、GCM tag 失败、SHA-256 不匹配 |
| 413 | `PAYLOAD_TOO_LARGE` | `文件超过 10 MB 限制` | 上传 > 10,485,760 字节 |
| 429 | `ACCOUNT_LOCKED` | `账户已锁定，请 5 分钟后再试` | 登录失败达到 5 次后的锁定期 |
| 500 | `INTERNAL_ERROR` | `服务器内部错误` | 未预期异常；正文不含细节 |

#### 3.2.1 400 的具体文案（同一校验只用一条）

| 场景 | `message` |
|---|---|
| 用户名格式 | `用户名须为 4-32 位字母、数字、下划线、点或短横线` |
| 用户名重复 | `用户名已被使用` |
| 口令格式 | `口令至少 8 位且同时包含字母与数字` |
| 原口令错误 | `原口令错误` |
| 文件为空或超限 | 超限用 413；空文件用 `文件内容为空`（400） |
| 文件类型 | `不支持的文件类型` |
| 文件名 | `文件名不合法` |
| 分页参数 | `分页参数不合法` |
| 接收者 | `接收者不存在或未启用` |
| 权限类型 | `权限类型不合法` |
| 过期时间 | `过期时间不合法` |
| 账户状态 | `账户状态不合法` |
| 授权给自己 | `不能授权给自己` |
| 授权给文件所有者 | `不能授权给文件所有者` |

### 3.3 403/404 口径（S-05 的硬约束）

1. 对**非所有者**的 `GET /api/files/{id}`、`GET /api/files/{id}/content`、`DELETE /api/files/{id}`、`POST /api/files/{id}/permissions`、`DELETE /api/files/{id}/permissions/{granteeId}`：
   - 目标 id 存在但无权 → **403**；
   - 目标 id 不存在 → **403**；
   - 两者响应体**逐字节相同**：`{"code":"FORBIDDEN","message":"文件不存在或无权访问"}`。
2. **唯一例外**：所有者访问自己**已删除**的文件 → **404** `{"code":"NOT_FOUND","message":"资源不存在"}`。
3. 列表接口不返回无权文件；不存在的 id 不出现在列表。
4. 任何 403/404 响应正文不得包含文件 id、原始名、所有者、存储键、是否存在等可区分信息。
5. 测试必须同时打"存在的他人文件 id"和"随机不存在 id"，断言状态码与响应体字节一致（TC-R18）。

### 3.4 REST 接口总表

> 权限列：`公开` = 无需登录；`已登录` = 任意 ACTIVE 账户；`所有者` = `files.owner_id`；`VIEW/DOWNLOAD` = 有效授权；`ADMIN` = 管理员。
> CSRF 列：`是` = 状态变更，必须带令牌；`—` = 不需要。

| 方法 | 路径 | 入参 | 出参 | 所需权限 | 错误码 |
|---|---|---|---|---|---|
| GET | `/api/auth/csrf` | 无 | `{token,headerName,parameterName}` | 公开 | 500 |
| POST | `/api/auth/register` | JSON `{username,password}` | 201 `{id,username,role}` | 公开；CSRF 是 | 400/403/500 |
| POST | `/api/auth/login` | JSON `{username,password}` | 200 `{username,role}` + 新会话 | 公开；CSRF 是 | 400/401/429/500 |
| POST | `/api/auth/logout` | 无 | 204 | 已登录；CSRF 是 | 401/403/500 |
| PUT | `/api/auth/password` | JSON `{oldPassword,newPassword}` | 204 | 已登录；CSRF 是 | 400/401/403/500 |
| GET | `/api/auth/me` | 无 | 200 `{username,role}` | 已登录 | 401/500 |
| POST | `/api/files` | multipart `file` | 201 元信息 + `Location` | 已登录；CSRF 是 | 400/401/403/413/500 |
| GET | `/api/files?page={n}&q={text}` | `page` 可选；`size` 缺省或 20；`q` 可选（文件名模糊搜索） | 200 `{items,page,size,total,totalPages}` | 已登录 | 400/401/500 |
| GET | `/api/files/{id}` | 路径 id | 200 元信息（5 项 + id） | 所有者 / VIEW / DOWNLOAD | 401/403/404/500 |
| GET | `/api/files/{id}/content` | 路径 id | 200 明文字节流 | 所有者 / DOWNLOAD | 401/403/404/409/500 |
| DELETE | `/api/files/{id}` | 路径 id | 204 | **仅所有者**；CSRF 是 | 401/403/404/500 |
| GET | `/api/files/{id}/permissions` | 路径 id | 200 `{items:[...]}` | 所有者 / ADMIN | 401/403/404/500 |
| POST | `/api/files/{id}/permissions` | JSON `{granteeUsername,permission,expiresAt?}` | 201 授权记录 | 所有者 / ADMIN；CSRF 是 | 400/401/403/404/500 |
| DELETE | `/api/files/{id}/permissions/{granteeId}` | 路径 id + granteeId | 204 | 所有者 / ADMIN；CSRF 是 | 401/403/404/500 |
| GET | `/api/admin/users?page={n}&size={m}` | 分页 | 200 `{items,page,size,total,totalPages}` | ADMIN | 400/401/403/500 |
| PATCH | `/api/admin/users/{id}/status` | JSON `{status}` | 200 `{id,username,status}` | ADMIN；CSRF 是 | 400/401/403/404/500 |
| GET | `/api/admin/audit-logs?page={n}&size={m}` | 分页 + 可选 `action`,`actor`,`from`,`to` | 200 `{items,page,size,total,totalPages}` | ADMIN | 400/401/403/500 |

**页面路由（P4 Thymeleaf；R-08 的"页面 302"口径）**：

| 方法 | 路径 | 权限 | 未登录 | 已登录无权 |
|---|---|---|---|---|
| GET | `/login` | 公开 | 200 | 200 |
| GET | `/register` | 公开 | 200 | 200 |
| GET | `/files` | 已登录 | 302 `/login` | — |
| GET | `/files/{id}` | 所有者 / VIEW / DOWNLOAD | 302 `/login` | 403 页面（无文件信息） |
| GET | `/admin/users` | ADMIN | 302 `/login` | 403 页面 |
| GET | `/admin/audit` | ADMIN | 302 `/login` | 403 页面 |

### 3.5 认证接口细节

#### 3.5.1 `GET /api/auth/csrf`

- 作用：为后续状态变更请求获取 CSRF 令牌；同时建立会话。
- 响应 200：

```json
{"token":"<32+ 字符>","headerName":"X-CSRF-TOKEN","parameterName":"_csrf"}
```

- 令牌存放在 `HttpSession`，使用 Spring Security `HttpSessionCsrfTokenRepository`；前端把 `token` 放入 `X-CSRF-TOKEN` 请求头。
- 该 GET 不要求登录，不写审计。

#### 3.5.2 `POST /api/auth/register`

- 请求：

```json
{"username":"alice","password":"Aa123456"}
```

- 校验顺序：用户名格式 → 口令格式 → 用户名唯一（服务端转小写后比较）。
- 成功 201：

```json
{"id":1,"username":"alice","role":"USER"}
```

- 失败：
  - 用户名/口令格式不合法 → 400 `VALIDATION_ERROR`；
  - 用户名重复 → 400 `VALIDATION_ERROR`，`message`=`用户名已被使用`（允许提示重复，见 intent §1.4-7）；
  - 响应不包含口令、哈希。
- 注册成功不自动登录；客户端需再调登录。
- 审计：注册不强制写审计（R-33 的 7 类事件不含注册）；可写 `LOGIN_SUCCESS` 之外的事件时不得新增未定义 action。

#### 3.5.3 `POST /api/auth/login`

- 请求：

```json
{"username":"alice","password":"Aa123456"}
```

- 成功 200：

```json
{"username":"alice","role":"USER"}
```

  - 登录前会话（若有）必须失效并更换会话 id（`changeSessionId()`）。
  - `failed_attempts=0`、`locked_until=NULL`。
  - Cookie：`JSESSIONID`，`HttpOnly`，`SameSite=Lax`，`Path=/`。
  - 审计 `LOGIN_SUCCESS`，`resource_type=SESSION`，`resource_id=NULL`，`result=SUCCESS`。
- 失败：
  - 账户不存在、口令错误、账户被禁用 → **401**，正文逐字节相同：
    `{"code":"AUTHENTICATION_FAILED","message":"用户名或口令错误"}`。
  - 第 1–5 次失败 → 401；第 5 次失败时写入 `locked_until = now + 5 分钟`。
  - 第 6 次起（锁定期内，含正确口令）→ **429**：
    `{"code":"ACCOUNT_LOCKED","message":"账户已锁定，请 5 分钟后再试"}`。
  - 锁定期满后的第一次尝试：允许验证；验证前把 `failed_attempts` 归零，重新从 0 计数。
- **不存在的用户名也计数**：使用进程内有界 `login_throttle`（最多 10,000 个用户名，TTL 10 分钟）执行同样的 5 次/5 分钟策略；不得因为用户不存在就跳过计数（intent §7.6）。
- 审计：
  - 失败 → `LOGIN_FAILURE`，`result=FAILURE`，`reason_code=BAD_CREDENTIALS`（不区分不存在/口令错）。
  - 锁定 → `LOGIN_LOCKED`，`result=DENIED`，`reason_code=LOCKED`。
  - `actor_name` = 提交的用户名（小写、截断 32、去 CR/LF）；`actor_id` 存在则为 id，否则 NULL。

#### 3.5.4 `POST /api/auth/logout`

- 成功 204；服务端 `session.invalidate()`；清除 Cookie。
- 审计 `LOGOUT`，`result=SUCCESS`。
- 退出后旧 Cookie 重放：API 401，页面 302。

#### 3.5.5 `PUT /api/auth/password`

- 请求：

```json
{"oldPassword":"Aa123456","newPassword":"Bb654321"}
```

- 先验证旧口令；错误 → 400 `VALIDATION_ERROR`，`message=原口令错误`，口令不变。
- 新口令校验同注册（8–72 字节、字母 + 数字）。
- 成功 204；该用户**所有**已有会话立即失效（含当前会话）；审计 `PASSWORD_CHANGE`，`result=SUCCESS`。
- 新口令登录成功；旧口令登录 401。

#### 3.5.6 `GET /api/auth/me`

- 200：

```json
{"username":"alice","role":"USER"}
```

- 用于页面/测试确认当前身份；不返回 id、哈希、状态细节。

### 3.6 文件接口细节

#### 3.6.1 元信息 JSON（`FileMetadata`）

```json
{
  "id": 42,
  "originalName": "report.pdf",
  "size": 1048576,
  "mimeType": "application/pdf",
  "uploadedAt": "2026-11-23T21:00:00.123+08:00",
  "owner": "alice"
}
```

- 恰好这 6 个字段；`id` 为编号，其余 5 项对应 R-15。
- **禁止**出现：`storageKey`、`sha256`、`nonce`、`path`、`absolutePath`、`directory`、`key`、`encrypted`。
- `owner` 是用户名，不是磁盘路径。

#### 3.6.2 `POST /api/files`（上传）

- `Content-Type: multipart/form-data`，字段名 `file`；一次只接受 1 个文件。
- 处理顺序（任一步失败都不落业务对象）：
  1. 认证 + CSRF；
  2. 文件名校验（§6.7.3）；
  3. 扩展名白名单与内容识别（§6.7.2）；
  4. 大小限制（1..10,485,760 字节；空文件 400，超限 413）；
  5. 生成 `storage_key`（32 字节 `SecureRandom` → 64 hex）与 12 字节 nonce；
  6. 流式：读明文 → 计算 SHA-256 → AES-GCM 加密 → 写临时密文；
  7. 原子移动到 `objects/<key[0:2]>/<key[2:4]>/<key>`；
  8. 插入 `files` 行；失败则删除刚写入的对象；
  9. 审计 `FILE_UPLOAD`。
- 成功 201，`Location: /api/files/{id}`，正文为元信息。
- 失败：
  - 类型/文件名/空文件 → 400；
  - 超限 → 413；
  - 未登录 → 401；CSRF 失败 → 403；
  - 存储失败 → 500，且不留下 `files` 行。
- 同名文件不覆盖：每次都生成新 `storage_key`，插入新行（R-17）。
- 上传成功后临时文件必须清理；存储目录只保留最终密文对象。

#### 3.6.3 `GET /api/files`（列表）

- 查询参数：`page`（默认 0，`>=0`）；`size` 只能缺省或 20，否则 400；`q` 可选，按 `original_name` 模糊搜索，长度 0–100，绑定为 `LIKE CONCAT('%', #{q}, '%')`（R-28 的"搜索"入口）。
- 可见集合 = 本人拥有的文件 ∪ 对本人有**有效授权**（`revoked_at IS NULL` 且未过期）的文件；去重。
- 排序：`created_at DESC, id DESC`。
- 响应 200：

```json
{
  "items": [ { "id": 42, "originalName": "report.pdf", "size": 1048576,
               "mimeType": "application/pdf",
               "uploadedAt": "2026-11-23T21:00:00.123+08:00",
               "owner": "alice" } ],
  "page": 0,
  "size": 20,
  "total": 25,
  "totalPages": 2
}
```

- 25 个本人文件 + 3 个他人未授权：第 1 页 20 条、第 2 页 5 条，他人 0 条（TC-R12）。
- 审计：列表查询不写审计（R-33 的 7 类事件不含浏览）；如后续需要，必须新增 action 并走迁移。

#### 3.6.4 `GET /api/files/{id}`（详情）

- 授权：所有者，或对本人有有效 `VIEW`/`DOWNLOAD` 授权。
- 200：元信息（同 §3.6.1）。
- 403/404 按 §3.3。
- 响应中不得出现存储键、哈希、nonce、真实路径。

#### 3.6.5 `DELETE /api/files/{id}`（删除）

- 授权：**仅所有者**（ADMIN 不是所有者也不能删；ADMIN 只能管账户与审计）。
- 成功 204：
  - 删除 `files` 行（`file_permissions` 级联删除）；
  - 删除磁盘对象（`objects/.../<storage_key>`）；
  - 审计 `FILE_DELETE`，`result=SUCCESS`，`resource_type=FILE`，`resource_id=<id>`。
- 所有者删除后再次 GET/DELETE 自己该 id → 404（唯一允许 404 的文件场景）。
- 非所有者删除 → 403（存在与不存在同响应）；文件仍可被所有者正常下载，SHA-256 不变。
- 审计保留：`audit_logs.resource_id` 记录原 id，不因文件删除而删除。

#### 3.6.6 `GET /api/files/{id}/content`（下载）

- 授权：所有者，或有效 `DOWNLOAD` 授权（`VIEW` 不能下载）。
- 前置校验顺序：
  1. 认证；
  2. 文件级授权（失败按 §3.3，403）；
  3. 读取 `files` 行（不存在且是所有者 → 404；非所有者 → 403）；
  4. 读取密文对象；不存在 → 500 `INTERNAL_ERROR`（数据不一致，不向非所有者泄露）；
  5. 解密 + GCM tag 校验；
  6. 重算明文 SHA-256，与 `files.sha256` 常量时间比较；
  7. 校验 `size_bytes` 与实际明文长度一致；
  8. **全部通过后**才写响应正文。
- 成功 200：
  - `Content-Type` = `files.mime_type`；
  - `Content-Length` = 明文长度；
  - `Content-Disposition: attachment; filename="<ASCII 安全回退>"; filename*=UTF-8''<percent-encoded>`；
  - `Cache-Control: no-store`；
  - 正文字节与上传前逐字节一致（R-13）。
- 失败：
  - 解密/tag/SHA/长度任一失败 → **409** `INTEGRITY_FAILURE`，**不返回任何明文文件字节**（错误体按 §3.2，正文中不含文件内容），审计 `INTEGRITY_FAILURE`（`result=FAILURE`）（R-26）。
  - 授权失败 → 403；未登录 → 401。
- 审计：成功下载写 `FILE_DOWNLOAD`，`result=SUCCESS`；失败写 `INTEGRITY_FAILURE` 或 `ACCESS_DENIED`。
- 实现约束：解密在内存中完成（单文件 ≤ 10 MB），**不得**把明文写入磁盘临时文件。

### 3.7 授权接口细节

#### 3.7.1 `POST /api/files/{id}/permissions`

- 请求：

```json
{"granteeUsername":"bob","permission":"DOWNLOAD","expiresAt":"2026-12-31T23:59:59.000+08:00"}
```

  - `expiresAt` 可省略（NULL = 长期有效直到撤销）；必须是未来时间，且不超过 now + 365 天（防止误设 100 年）。
- 授权人：所有者或 ADMIN。
- 接收者：必须存在且 `status=ACTIVE`；不能是自己；不能是文件所有者。
- `permission`：`VIEW` 或 `DOWNLOAD`。
- 成功 201：

```json
{"id":7,"fileId":42,"grantee":"bob","permission":"DOWNLOAD",
 "expiresAt":"2026-12-31T23:59:59.000+08:00","revokedAt":null}
```

- 重复授权：更新已有行（清空 `revoked_at`，覆盖 `permission`/`expires_at`），返回 201（幂等 upsert）。
- 审计 `PERMISSION_GRANT`，`result=SUCCESS`，`resource_type=PERMISSION`，`resource_id=<授权 id>`。
- 失败：非所有者/非 ADMIN → 403；接收者不存在/禁用 → 400；授权给自己 → 400；文件不存在且非所有者 → 403（§3.3）。

#### 3.7.2 `DELETE /api/files/{id}/permissions/{granteeId}`

- 授权人：所有者或 ADMIN。
- 成功 204：`revoked_at = now`（不物理删除，保留历史）；下一次访问立即拒绝。
- 已撤销/不存在 → 404（对有权者）或 403（对无权者）。
- 审计 `PERMISSION_REVOKE`，`result=SUCCESS`。
- 撤销后 1 秒内发起的 10 次访问 → 10 次 403（TC-R20）。

#### 3.7.3 `GET /api/files/{id}/permissions`

- 授权人：所有者或 ADMIN。
- 200：`{items:[{id,fileId,grantee,permission,expiresAt,revokedAt}]}`，只返回未删除的授权记录（含已撤销，便于管理；`revokedAt` 非空表示历史）。
- 不返回接收者口令、会话、邮箱等。

### 3.8 管理端接口细节

#### 3.8.1 `GET /api/admin/users`

- ADMIN only。
- 200 分页：`{items:[{id,username,role,status,createdAt}],page,size,total,totalPages}`。
- 不返回 `password_hash`、`failed_attempts`、`locked_until`（避免给管理端额外攻击面）。

#### 3.8.2 `PATCH /api/admin/users/{id}/status`

- ADMIN only；请求 `{"status":"DISABLED"}` 或 `{"status":"ACTIVE"}`。
- 成功 200：`{id,username,status}`。
- 禁用：目标账户下一次请求即被拒（API 401，页面 302）；该用户已有会话立即失效。
- 不允许管理员禁用自己（400 `不能禁用当前管理员账户`），避免自锁。
- 审计 `USER_STATUS_CHANGE`，`resource_type=USER`，`resource_id=<目标 id>`，`result=SUCCESS`。

#### 3.8.3 `GET /api/admin/audit-logs`

- ADMIN only。
- 查询参数：`page`（默认 0）、`size`（默认 20，1–100）、`action`（枚举，可选）、`actor`（用户名，可选）、`from`/`to`（ISO-8601，可选）。
- 排序固定 `created_at DESC, id DESC`。
- 200 分页：`items` 中每条恰好包含：
  `id, actor, action, resourceType, resourceId, result, sourceIp, userAgent, reasonCode, createdAt`。
  - `actor` 是 `actor_name`；不返回 `actor_id` 之外的账号敏感字段。
- 每次查询本身写一条 `AUDIT_QUERY` 审计（`resource_type=AUDIT_LOG`，`resource_id=NULL`，`result=SUCCESS`），使"查审计"本身留痕（R-34）。
- 普通用户 → 403 `拒绝访问`；未登录 → 401。

### 3.9 权限矩阵（服务端唯一判定）

| 动作 | 所有者 | 接收者 VIEW | 接收者 DOWNLOAD | ADMIN（非所有者） | 匿名 |
|---|---|---|---|---|---|
| 列出自己可见文件 | ✅ | ✅（仅被授权项） | ✅（仅被授权项） | ✅（自己的 + 被授权） | ❌ 401 |
| 查看元信息 | ✅ | ✅ | ✅ | ❌ 403（除非是所有者/接收者） | ❌ 401 |
| 下载内容 | ✅ | ❌ 403 | ✅ | ❌ 403（R-22） | ❌ 401 |
| 删除 | ✅ | ❌ 403 | ❌ 403 | ❌ 403 | ❌ 401 |
| 授予权限 | ✅ | ❌ 403 | ❌ 403 | ✅ | ❌ 401 |
| 撤销权限 | ✅ | ❌ 403 | ❌ 403 | ✅ | ❌ 401 |
| 查看授权列表 | ✅ | ❌ 403 | ❌ 403 | ✅ | ❌ 401 |
| 管理账户状态 | ❌ 403 | ❌ 403 | ❌ 403 | ✅ | ❌ 401 |
| 查询审计 | ❌ 403 | ❌ 403 | ❌ 403 | ✅ | ❌ 401 |

**关键点**：接收者不能转授（R-19）；ADMIN 不能读明文（R-22）；ADMIN 不是所有者时删除也 403（R-14 仅所有者）。

### 3.10 状态码矩阵（按接口 × 身份）

| 接口 | 匿名 | 普通用户（有权） | 普通用户（无权/不存在） | ADMIN（非所有者） |
|---|---|---|---|---|
| `GET /api/files/{id}` | 401 | 200 | 403 | 403 |
| `GET /api/files/{id}/content` | 401 | 200 | 403 | 403 |
| `DELETE /api/files/{id}` | 401 | 204（仅所有者） | 403 | 403 |
| `POST /api/files/{id}/permissions` | 401 | 201（仅所有者） | 403 | 201 |
| `GET /api/admin/**` | 401 | 403 | 403 | 200 |

> 上表的 403 正文：文件级用 `文件不存在或无权访问`；管理端用 `拒绝访问`。

### 3.11 未登录拦截的 8 个受保护地址（R-08）

| # | 地址 | 未登录预期 |
|---|---|---|
| 1 | `GET /files`（页面） | 302 `/login` |
| 2 | `GET /files/{id}`（页面） | 302 `/login` |
| 3 | `GET /api/files` | 401 |
| 4 | `GET /api/files/{id}` | 401 |
| 5 | `GET /api/files/{id}/content` | 401 |
| 6 | `PUT /api/auth/password` | 401 |
| 7 | `GET /api/admin/users` | 401 |
| 8 | `GET /api/admin/audit-logs` | 401 |

- 页面 302 的目标固定为 `/login`；接口 401 的正文固定为 `{"code":"UNAUTHENTICATED","message":"未登录或会话已失效"}`。
- 这 8 个地址的响应中不得出现文件内容、文件名、所有者、存储路径或审计数据。

---

## 4. 加密与密钥

### 4.1 算法参数（写死）

| 参数 | 值 |
|---|---|
| 算法 | **AES-256-GCM**；JCA 变换 `AES/GCM/NoPadding` |
| 密钥长度 | 256 位（32 字节） |
| nonce | **96 位（12 字节）**，每次加密由 `SecureRandom` 新生成 |
| tag | **128 位（16 字节）**，`GCMParameterSpec(128, nonce)` |
| AAD | ASCII `SFSv1`（4 字节，版本绑定；不是秘密） |
| 存储格式 | **`nonce(12) \|\| ciphertext(N) \|\| tag(16)`**，无额外头部、无 Base64、无换行 |
| 密文文件大小 | `12 + N + 16` 字节（N = 明文大小） |
| 摘要 | 明文 SHA-256（64 位小写十六进制） |
| 密钥来源 | `SFS_MASTER_KEY` 环境变量，Base64 编码的 32 字节 |
| 密钥生命周期 | 进程启动加载到内存；不落盘、不入库、不进日志；本项目不做轮换 |

### 4.2 落盘格式（逐字节）

```text
offset 0            12                           12+N                12+N+16
       +-------------+----------------------------+-------------------+
       | nonce (12B) | ciphertext (N bytes)       | GCM tag (16B)     |
       +-------------+----------------------------+-------------------+
```

- 第 1–12 字节是 nonce；`files.nonce` 必须与这 12 字节完全一致。
- 第 13 字节起是密文；最后 16 字节是 tag。
- 不写魔数、不写版本号、不写原始文件名、不写明文长度（长度由 `files.size_bytes` 与对象大小推导）。
- 文件头前 16 字节与原始文件头前 16 字节必须不同（R-23 验收）。

### 4.3 nonce 规则

1. 每次加密（每次上传，包括同一明文、同一用户、同一秒）都必须调用 `SecureRandom.nextBytes(new byte[12])` 生成新 nonce。
2. 禁止：固定 nonce、计数器 nonce、从文件名/用户 id/时间戳推导 nonce、复用同一 nonce 加密两份数据。
3. nonce 与密文一起保存（文件头 + `files.nonce`）；解密只读文件头，不信任数据库中的 nonce 作为唯一来源，必须校验二者一致。
4. 验收：同一主密钥下加密 1000 次，nonce 去重后仍为 1000 个（TC-R24）。

### 4.4 主密钥加载

- 启动时读取环境变量 `SFS_MASTER_KEY`：
  1. 缺失、空白、Base64 解码失败、解码后长度 ≠ 32 字节 → **启动失败**；
  2. 输出且仅输出一条明确错误：`SFS_MASTER_KEY is missing or invalid: expected Base64-encoded 32 bytes`；
  3. 错误信息与日志**不得**包含变量值、前后缀、长度以外的信息。
- 禁止：写在 `application.yml`、`.env`、源码常量、测试资源、SQL、日志、异常页、Git 历史。
- 生成方式（人工，P3/P4 执行）：`SecureRandom` 32 字节 → Base64 → 注入环境变量；不通过 AI 会话生成或写入。
- 生产实现 `EnvironmentMasterKeyProvider` **只读** `System.getenv("SFS_MASTER_KEY")`，不读 Spring 配置属性。
- 测试：由 `@TestConfiguration` 提供同接口的内存 `MasterKeyProvider`，密钥在运行时生成（仓库 0 处字面量）；该配置只进入测试上下文，不改变生产路径。启动失败用例用独立 `ApplicationContextRunner` 或单独进程验证。
- 验收命令中的密钥/口令字面量扫描必须 0 命中；`SFS_MASTER_KEY` 只以变量名出现，后面不得跟值。

### 4.5 上传流水线（安全顺序）

```text
multipart 输入
  → 认证 + CSRF
  → 文件名/扩展名/内容识别（拒绝则 400，临时文件清理）
  → 大小 1..10485760（超限 413）
  → storage_key = SecureRandom(32) → hex
  → nonce = SecureRandom(12)
  → 写临时文件：nonce(12) + CipherOutputStream(AES/GCM/NoPadding, key, GCMParameterSpec(128,nonce), AAD="SFSv1")
      同时 DigestInputStream 计算明文 SHA-256
  → 关闭流（GCM 自动追加 16 字节 tag）
  → 原子移动到 objects/ab/cd/<storage_key>
  → INSERT files(owner_id, original_name, storage_key, size_bytes, mime_type, sha256, nonce)
  → 失败则删除对象；成功写 FILE_UPLOAD 审计
```

- 明文**不落盘**：加密在流式读取时完成；临时文件从第一个字节起就是 `nonce||ciphertext||tag`。
- 临时文件目录必须在存储根内的 `tmp/`，且与 `objects/` 同一文件系统，保证原子移动。
- 若数据库插入失败，必须删除已移动的对象；不得留下无主密文。

### 4.6 下载流水线（先校验、后输出）

```text
GET /api/files/{id}/content
  → 认证
  → 文件级授权（403 统一）
  → SELECT files 行
  → 读对象文件：前 12 字节 nonce，其余 ciphertext||tag
  → 校验文件头 nonce == files.nonce（不一致 → 409）
  → CipherInputStream 解密（先 updateAAD("SFSv1")）到内存 ByteArrayOutputStream（≤10MB）
  → 关闭流，GCM tag 校验（失败 → 409）
  → 重算明文 SHA-256，MessageDigest.isEqual 与 files.sha256 比较（失败 → 409）
  → 校验明文长度 == files.size_bytes（失败 → 409）
  → 全部通过：写 200 响应正文
  → 成功写 FILE_DOWNLOAD 审计；失败写 INTEGRITY_FAILURE 审计
```

- **关键**：任何校验失败时，不得返回任何明文文件字节；可返回 §3.2 的 409 错误体；不得先输出部分明文再报错。
- 解密缓冲在内存，单文件 ≤ 10 MB；不创建明文临时文件。
- 对象文件缺失/大小 < 28 字节 → 409 或 500（数据不一致）；对外不泄露路径。
- 校验使用常量时间比较，避免摘要比较侧信道。

### 4.7 篡改与异常处理

| 情形 | 响应 | 审计 |
|---|---|---|
| 密文改 1 字节 | 409 `INTEGRITY_FAILURE`，明文文件字节 0 | `INTEGRITY_FAILURE`，`result=FAILURE`，`reason_code=TAMPERED` |
| 文件头 nonce 与 DB 不一致 | 409，明文文件字节 0 | 同上，`reason_code=NONCE_MISMATCH` |
| SHA-256 不匹配（解密成功但内容不符） | 409，明文文件字节 0 | 同上，`reason_code=DIGEST_MISMATCH` |
| 对象文件缺失 | 500 `INTERNAL_ERROR`（不返回路径） | `INTEGRITY_FAILURE`，`reason_code=OBJECT_MISSING` |
| 未授权访问 | 403（统一） | `ACCESS_DENIED`，`reason_code=NOT_OWNER` 或 `NO_GRANT` |

- 校验失败**不自动删除**被篡改对象（保留证据）；由管理员在 P5 取证后人工处理。
- 审计写入失败不得导致下载内容被返回（先审计成功再写正文，或至少在同一事务/补偿中保证；具体实现见 P4）。

### 4.8 加密相关禁止事项

| 禁止 | 原因 |
|---|---|
| `AES/ECB/*`、`AES/CBC/*`、固定 IV | 模式不安全 / 可篡改 |
| 复用 nonce、固定 nonce、计数器 nonce | GCM 下复用 nonce 会泄露密钥流 |
| 把密钥写在 `application.yml`、常量、测试资源 | S-13 直接失败 |
| 用 `String` 保存密钥后长期驻留 | 应使用 `byte[]`/`SecretKeySpec`，用后清零（尽力） |
| 把明文写入 `tmp` 再加密 | 磁盘出现明文，S-07 失败 |
| 下载时先输出再校验 | 篡改内容可能外泄 |
| 用 `==` 比较摘要 | 时序侧信道；用 `MessageDigest.isEqual` |
| 把密钥/明文放审计 `reason_code`/`detail` | 审计白名单外泄 |

---

## 5. 日志、审计与脱敏

### 5.1 审计事件目录（action 白名单）

| action | 触发 | resource_type | result | reason_code 示例 |
|---|---|---|---|---|
| `LOGIN_SUCCESS` | 登录成功 | `SESSION` | `SUCCESS` | — |
| `LOGIN_FAILURE` | 口令错/账户不存在/已禁用 | `SESSION` | `FAILURE` | `BAD_CREDENTIALS` |
| `LOGIN_LOCKED` | 锁定期内尝试 | `SESSION` | `DENIED` | `LOCKED` |
| `LOGOUT` | 主动退出 | `SESSION` | `SUCCESS` | — |
| `PASSWORD_CHANGE` | 修改口令成功/失败 | `USER` | `SUCCESS`/`FAILURE` | `BAD_OLD_PASSWORD` |
| `USER_STATUS_CHANGE` | 管理员启停账户 | `USER` | `SUCCESS` | — |
| `FILE_UPLOAD` | 上传成功/被拒 | `FILE` | `SUCCESS`/`DENIED` | `OVERSIZE`/`BAD_TYPE`/`BAD_NAME` |
| `FILE_DOWNLOAD` | 下载成功 | `FILE` | `SUCCESS` | — |
| `FILE_DELETE` | 删除成功/被拒 | `FILE` | `SUCCESS`/`DENIED` | `NOT_OWNER` |
| `PERMISSION_GRANT` | 授权成功/失败 | `PERMISSION`/`FILE` | `SUCCESS`/`DENIED` | `NOT_OWNER`/`BAD_GRANTEE` |
| `PERMISSION_REVOKE` | 撤销成功/失败 | `PERMISSION`/`FILE` | `SUCCESS`/`DENIED` | `NOT_OWNER` |
| `ACCESS_DENIED` | 任意越权拒绝（文件/管理端） | `FILE`/`USER`/`AUDIT_LOG` | `DENIED` | `NOT_OWNER`/`NO_GRANT`/`ROLE_DENIED` |
| `INTEGRITY_FAILURE` | 解密/摘要/长度失败 | `FILE` | `FAILURE` | `TAMPERED`/`DIGEST_MISMATCH`/`NONCE_MISMATCH`/`OBJECT_MISSING` |
| `AUDIT_QUERY` | 管理员查询审计 | `AUDIT_LOG` | `SUCCESS` | — |

- R-33 的 7 类：登录成功/失败、上传、下载、删除、授权、撤销、越权拒绝；上表全部覆盖并多出退出、改密、状态变更、完整性、审计查询。
- 每条必须含 5 项要素：**操作者**（`actor_id`/`actor_name`）、**动作**（`action`）、**资源**（`resource_type`/`resource_id`）、**时间**（`created_at`）、**结果**（`result`）；来源（`source_ip`/`user_agent`）为第 6 项。

### 5.2 审计字段写入规则

| 字段 | 写入规则 |
|---|---|
| `actor_id` | 已认证：当前用户 id；匿名/不存在：NULL |
| `actor_name` | 已认证：当前用户名；登录失败：提交的用户名；系统事件：`system` |
| `action` | 只能取 §5.1 枚举；不得自由文本 |
| `resource_type` | 只能取枚举 |
| `resource_id` | 文件 id / 用户 id / 授权 id 的十进制字符串；无具体资源为 NULL；**不得**写原始文件名、路径、哈希、令牌 |
| `result` | `SUCCESS` / `FAILURE` / `DENIED` |
| `source_ip` | `request.getRemoteAddr()`；不信任 `X-Forwarded-For` |
| `user_agent` | 原始 UA 截断 255，去除 CR/LF；可为 NULL |
| `reason_code` | 只能取 §5.5 白名单；不得自由文本 |
| `created_at` | 服务端时间；不接受客户端时间 |

### 5.3 日志字段白名单

**审计日志（数据库）只允许以下列**：

`id, actor_id, actor_name, action, resource_type, resource_id, result, source_ip, user_agent, reason_code, created_at`

**应用日志（Logback）只允许以下字段**：

`timestamp, level, logger, thread, event_code, actor_name, resource_type, resource_id, result, reason_code, duration_ms, http_status`

- 应用日志不打印请求体、响应体、Cookie、Authorization、查询参数原值。
- 需要排障的字段：`event_code`（与 action 同名）、`resource_id`、`http_status`、`duration_ms`。

### 5.4 必须打码 / 必须隐去的值

| 值 | 处理 |
|---|---|
| 口令（明文） | **永不记录**；如框架/调试日志意外出现，输出 `[REDACTED]` |
| BCrypt 哈希 | 不记录；审计/响应/管理端都不返回 |
| `SFS_MASTER_KEY` / 数据库口令 | 永不记录；异常信息只写"缺失/非法"，不写值 |
| `JSESSIONID` / CSRF token | 永不记录；日志中如需要只写 `[REDACTED]` |
| `Authorization` / `Cookie` Header | 永不记录 |
| 文件正文 / 明文片段 | 永不记录；错误信息只写大小/类型/摘要是否匹配 |
| 真实磁盘绝对路径 | 永不返回前端；日志只允许 `storage_key`（且仅 DEBUG 排障） |
| 堆栈 | 不返回用户；服务端日志可保留但不得含上述敏感值 |

### 5.5 `reason_code` 白名单

`BAD_CREDENTIALS`、`LOCKED`、`BAD_OLD_PASSWORD`、`ACCOUNT_DISABLED`、`NOT_OWNER`、`NO_GRANT`、`GRANT_EXPIRED`、`GRANT_REVOKED`、`ROLE_DENIED`、`CSRF`、`OVERSIZE`、`BAD_TYPE`、`BAD_NAME`、`BAD_GRANTEE`、`TAMPERED`、`DIGEST_MISMATCH`、`NONCE_MISMATCH`、`OBJECT_MISSING`、`SESSION_EXPIRED`。

- 登录失败不区分"用户不存在/口令错"：统一 `BAD_CREDENTIALS`（即使审计只给管理员看，也不落可枚举字段）。
- 禁止在 `reason_code` 中写用户名、文件 id、异常类名、SQL、路径。

### 5.6 应用日志配置要求（P3 落地）

- Logback 输出到控制台 + 文件（`logs/app.log`，已被 `.gitignore` 排除）。
- 级别：生产 `INFO`；`org.springframework.security` 不高于 `INFO`；禁止 `DEBUG` 打印请求体。
- 审计日志与业务日志分离：审计只经 `AuditService` 写库；业务日志不得复制审计全量字段。
- 异常处理：`@RestControllerAdvice` 统一转换为 §3.2 错误体；`server.error.include-stacktrace=never`、`include-message=never`、`include-exception=false`、`include-binding-errors=never`。

---

## 6. 认证、会话、授权与输入校验

### 6.1 口令

- 算法：BCrypt（Spring Security `BCryptPasswordEncoder(10)`）；只存 60 字符哈希。
- 校验：8–72 字节 UTF-8；至少 1 个 ASCII 字母 + 1 个数字；允许符号；不裁剪内部空格；拒绝控制字符。
- 注册/改密时校验；登录时不校验格式（避免通过格式差异枚举），直接比对。
- 任何日志、响应、审计不出现明文或哈希。

### 6.2 登录失败限速

- 计数键：提交的用户名（小写、trim）。
- 已存在账户：`users.failed_attempts` / `users.locked_until` 持久化；成功登录清零。
- 不存在账户：进程内有界 `login_throttle`（`LinkedHashMap` LRU，最多 10,000 键，TTL 10 分钟），同样 5 次/5 分钟；返回 429 的节奏与真实账户一致。
- 第 5 次失败写入锁定；第 6 次起 429；锁定到期后允许尝试并清零。
- 锁定期间正确口令也 429，且不重置锁定时间。
- 并发下用原子操作/加锁，避免竞态把 5 次放大。

### 6.3 会话

- 登录成功：`changeSessionId()`；旧会话 id 失效；预置会话标识不能继承认证态（S-09）。
- 空闲超时：30 分钟；`server.servlet.session.timeout=30m`。
- Cookie：`JSESSIONID`、`HttpOnly`、`SameSite=Lax`、`Path=/`；HTTPS 时加 `Secure`；本地 HTTP 演示可 `Secure=false`。
- 退出：`session.invalidate()` + 清 Cookie；旧 Cookie 重放 401/302。
- 改密：该用户全部会话失效（`SessionRegistry` 或等价机制）。
- 禁用：下一次请求即失效（每请求校验 `status`，或禁用时主动过期该用户会话）。
- 并发会话数不限制（NFR-01 需要同账号 20 会话）；不引入额外会话表。

### 6.4 CSRF

- 所有状态变更（POST/PUT/PATCH/DELETE）校验 CSRF；登录、注册、退出也不例外。
- 令牌仓库：`HttpSessionCsrfTokenRepository`；Header `X-CSRF-TOKEN`，参数 `_csrf`。
- 获取：`GET /api/auth/csrf`；页面由 Thymeleaf 自动注入隐藏域。
- 失败：403 `{"code":"FORBIDDEN","message":"拒绝访问"}`；不执行业务逻辑；数据 0 变化。
- Cookie `SameSite=Lax` 作为第二道防线。
- **超限上传的读取顺序（CR-003）**：容器 `max-file-size/max-request-size` 为 12 MB/13 MB，仅用于让
  `CsrfFilter` 读完 multipart 中的 `_csrf`；业务上限仍是 10,485,760 字节，由 `FileService` 判定。
  `Content-Length > 12 MB`（= 容器 `max-file-size`）的 multipart 请求，以及没有 `Content-Length` 的
  chunked multipart 请求，由 `UploadSizeGuardFilter` 在解析前 413 拒绝（浏览器 HTML / 程序 JSON）。
  本备注不改变上述任何 CSRF 语义。

### 6.5 授权判定位置

- 所有"当前用户 × 文件 × 动作"判定必须在 **service 层**；Controller 只做参数绑定与响应组装。
- 禁止只在前端隐藏按钮；禁止只靠 URL 不可猜；禁止把 owner_id 放在请求体让客户端自报。
- 判定输入只来自会话用户 + 路径 id + 数据库行；不信任 `X-User-Id`、`ownerId` 等客户端字段。
- 统一方法：`authorizeFile(user, fileId, action)`，返回允许/拒绝；拒绝抛统一异常 → 403 统一响应。

### 6.6 安全响应头

所有响应至少包含：

| Header | 值 |
|---|---|
| `X-Content-Type-Options` | `nosniff` |
| `X-Frame-Options` | `DENY` |
| `Content-Security-Policy` | `default-src 'self'; object-src 'none'; base-uri 'self'; frame-ancestors 'none'; form-action 'self'` |
| `Referrer-Policy` | `no-referrer` |
| `Permissions-Policy` | `camera=(), microphone=(), geolocation=()` |
| `Cache-Control` | 认证页面/接口 `no-store`；静态资源可缓存（不含敏感内容） |

- 错误页不含堆栈、异常类名、SQL、路径。
- 不返回 `Server` 版本细节（可选）。

### 6.7 输入校验

#### 6.7.1 用户名

- 先 `trim`，转小写；正则 `^[a-z0-9_.-]{4,32}$`。
- 拒绝空格、中文、`@`、`/`、控制字符、空字节。
- 唯一性在数据库层（CI 排序规则）保证；注册时先查再插，捕获唯一键冲突转 400。

#### 6.7.2 文件类型（内容优先）

| 扩展名（小写） | 识别规则 | 存储 MIME |
|---|---|---|
| `pdf` | 前 5 字节 `%PDF-` | `application/pdf` |
| `png` | 前 8 字节 `89 50 4E 47 0D 0A 1A 0A` | `image/png` |
| `jpg` / `jpeg` | 前 3 字节 `FF D8 FF` | `image/jpeg` |
| `docx` | ZIP（`PK\x03\x04`）且含 `[Content_Types].xml` 与 `word/document.xml` | `application/vnd.openxmlformats-officedocument.wordprocessingml.document` |
| `zip` | ZIP（`PK\x03\x04`）且不是 docx；合法中央目录 | `application/zip` |
| `txt` | 合法 UTF-8 文本、无 NUL、非二进制 | `text/plain` |
| `csv` | 合法 UTF-8 文本、无 NUL、非二进制 | `text/csv` |

- 扩展名必须属于 8 类白名单（大小写不敏感）；最终扩展名决定期望类型。
- 内容与期望类型不符 → 400 `不支持的文件类型`。
- 不信任客户端 `Content-Type`；不按扩展名直接当 MIME 返回。
- ZIP/docx 检查限制：条目数 ≤ 1000，解压总字节 ≤ 50 MB，条目名不得含 `..`/绝对路径；超限 → 400（zip bomb 防护）。
- 双扩展名：以最后一个扩展名为准；`a.pdf.exe` 因 `exe` 不在白名单而被拒；`a.exe.pdf` 若内容确为 PDF 则允许（服务端只当附件返回，不执行）。

#### 6.7.3 文件名（R-16）

- 长度 1–255 字符；NFC 规范化；拒绝控制字符（含 NUL、CR、LF）、`/`、`\`、`..` 路径段、绝对路径前缀（`/`、`\`、`C:`、`\\server`）、Windows 保留名（`CON`、`PRN`、`AUX`、`NUL`、`COM1-9`、`LPT1-9`）、结尾空格/点。
- 拒绝时 400 `文件名不合法`，不落盘。
- 净化不是"替换后继续"：本规格要求**拒绝**含路径语义的文件名，避免歧义。
- 原始名只存 `files.original_name`；落盘名永远是随机 `storage_key`。
- `Content-Disposition` 构造：ASCII 回退只保留 `[A-Za-z0-9._-]`，其余替换 `_`；`filename*` 用 UTF-8 百分号编码；杜绝 CR/LF 头注入。

#### 6.7.4 路径与存储

- 存储根：`SFS_STORAGE_ROOT`（默认 `./storage`），启动时解析为绝对路径并 `toRealPath()`。
- 对象路径：`<root>/objects/<key[0:2]>/<key[2:4]>/<key>`；临时：`<root>/tmp/`；回收：`<root>/trash/`（预留）。
- 每次拼接后 `normalize()` 并断言 `startsWith(root)`；不满足 → 500，拒绝写入。
- 存储根不得位于 Web 根目录（`src/main/resources/static`、`public`、`webapp`）之下。
- 通过 Web 地址直接请求存储对象 → 404（R-11）。

#### 6.7.5 SQL 注入（R-28）

- MyBatis 一律 `#{}`；禁止 `${}`（除非列名白名单，本项目无此需求）。
- 排序/分页/列名不接受客户端输入；分页只绑定 `LIMIT ? OFFSET ?`。
- 动态 `IN` 用 `<foreach>` 绑定；模糊查询用 `CONCAT('%', #{q}, '%')`。
- 异常不返回 SQL；日志不打印完整 SQL 参数值（只打印参数个数/类型）。

#### 6.7.6 XSS（R-29）

- Thymeleaf 一律 `th:text`；禁止 `th:utext`、`th:src="${...}"` 拼接用户输入。
- JSON 响应 `application/json`，不把用户输入当 HTML。
- 文件名、备注、共享说明按不可信文本处理；页面显示时转义。
- CSP 禁止内联脚本；禁止 `eval`。

#### 6.7.7 上传上限与 413 审计（CR-003）

- 业务上限不变：`1..10,485,760` 字节，超限 413 `文件超过 10 MB 限制`，判定在 `FileService`。
- 容器上限 `max-file-size: 12MB` / `max-request-size: 13MB` 只用于让 CSRF 读取 multipart token；
  `Content-Length > 12 MB` 的 multipart 请求（12–13 MB 不设死区）与无 `Content-Length` 的 chunked
  multipart 请求由 guard 在解析前 413（浏览器 HTML / 程序 JSON）。
- 页面级 413（应用层、容器 `uploadTooLarge`、guard）均写 `FILE_UPLOAD / FILE / DENIED / OVERSIZE`。

---

## 7. 非功能需求与并发模型（NFR-01 可执行参数）

### 7.1 NFR-01 的可执行定义

| 参数 | 值 | 说明 |
|---|---|---|
| 并发会话数 | **20** | 20 个独立 `JSESSIONID`，同一基准账户（或 4 个账户各 5 会话，二选一；默认同一账户） |
| 工作线程 | **20 个 OS 线程**，1 线程 = 1 会话 | Python `threading` / Java `ExecutorService` / JMeter 均可，但必须 20 并发 |
| 上传路数 | **5 路** | 5 个线程循环 `POST /api/files` |
| 下载路数 | **5 路** | 5 个线程循环 `GET /api/files/{id}/content`（下载自己最近上传的文件） |
| 浏览路数 | **10 路** | 10 个线程循环 `GET /api/files?page=0` |
| 持续时间 | **600 秒（10 分钟）** | 统计窗口 600 s；可另加 60 s 预热，预热不计入 |
| 上传大小分布 | 50% 1 MB、30% 5 MB、20% 10 MB | 用合法 PDF/PNG 样本填充；平均 3.5 MB |
| 上传思考时间 | 5–10 s 均匀分布 | 控制总写入量；预计 ≥ 300 次上传 |
| 下载思考时间 | 2–5 s 均匀分布 | 预计 ≥ 600 次下载 |
| 浏览思考时间 | 2–5 s 均匀分布 | 预计 ≥ 1500 次列表请求 |
| 启动方式 | 20 线程 `CountDownLatch` 同时起跑 | 记录每个请求的开始/结束时间 |
| 统计 | 每请求 CSV：`ts,thread,op,status,latency_ms,bytes` | 失败率 = 非 2xx 请求数 / 总请求数 |
| 通过标准 | HTTP **5xx = 0**；失败率 **≤ 1%**；p95 满足 NFR-02 | 任一不满足即 NFR-01/02 不通过 |

### 7.2 应用侧配套参数（P3 写入 `application.yml`）

```yaml
server:
  port: 8080
  servlet:
    session:
      timeout: 30m
      cookie:
        http-only: true
        same-site: lax
        secure: false          # HTTPS 时改 true
  tomcat:
    threads:
      max: 50                  # 20 并发会话 < 50，留余量
      min-spare: 20
    accept-count: 100
    max-connections: 200
  error:
    include-stacktrace: never
    include-message: never
    include-exception: false
    include-binding-errors: never

spring:
  servlet:
    multipart:
      max-file-size: 12MB      # 容器上限（CR-003）；业务上限 10,485,760 见 §6.7.7
      max-request-size: 13MB
      location: ${SFS_STORAGE_ROOT:./storage}/tmp
  datasource:
    hikari:
      maximum-pool-size: 20    # 与 20 会话匹配
      minimum-idle: 5
      connection-timeout: 3000
```

- JVM 基准参数：`-Xms512m -Xmx1024m -XX:+UseG1GC`；P5 记录实际值。
- Tomcat 线程 50 ≥ 20 会话 + 管理/健康检查余量；Hikari 20 连接 ≤ MySQL `max_connections`（默认 151）。
- 如果 20 会话下出现连接等待，优先查慢 SQL/阻塞 IO，不得简单把线程池调到 200 掩盖问题。

### 7.3 测量与证据

- 脚本位置（P5 建）：`tools/bench/loadgen.py` 或 `tools/bench/loadgen.java`；输出 `docs/evidence/P5-nfr01-requests.csv` 与 `docs/evidence/P5-nfr01-summary.md`。
- p95 用最近秩法（nearest-rank）：排序后取 `ceil(0.95 * N)` 位置。
- 失败率分母 = 全部请求（含 4xx/5xx）；NFR-01 只允许 ≤1% 的失败，且 5xx 必须 0。
- 基准前造数：1000 账户 / 5000 文件元信息用于 NFR-03；NFR-01 用独立基准账户，结束后清理。
- 记录环境：JDK 21.0.13.1、Boot 3.5.16、MySQL 9.6、Windows 11、磁盘剩余空间、JVM 参数、Tomcat/Hikari 配置。

### 7.4 NFR-02 / NFR-03 的验收点

| 指标 | 目标 | 测量 |
|---|---|---|
| 文件列表 p95 | ≤ 800 ms | 100 次 `GET /api/files?page=0` |
| 登录 p95 | ≤ 1000 ms | 100 次登录（BCrypt cost 10） |
| 10 MB 下载 p95 | ≤ 5 s（≥ 2 MB/s） | 100 次下载 10 MB 文件 |
| 1000 账户 / 5000 文件时列表 p95 | ≤ 1000 ms | 造数后 100 次列表 |
| 单文件上限 | 10 MB 整通过；+1 字节 413 | TC-R09 |
| 磁盘可用空间 | ≥ 1 GB 时可上传 | 基准前检查 |

### 7.5 其余 NFR 的落地约束

| NFR | 约束 |
|---|---|
| NFR-04 浏览器 | Chrome/Edge/Firefox ≥120 各最新两个大版本；1280×720+；6 条核心流程 100% 通过；不支持 IE |
| NFR-05 稳定性 | 连续 30 分钟演示脚本 0 崩溃/0 未处理异常页；重启后数据 100% 可读；冷启动 ≤30 s；健康检查 200（P3 加 `/health`） |
| NFR-06 可维护性 | 依赖单向：页面 → 接口 → 服务 → 数据；核心安全模块行覆盖 ≥80%、整体 ≥60%；新增模块对已有业务代码改动 0 处；编译警告 0 |
| NFR-07 可移植性 | 新机按 README ≤60 分钟跑通；JDK 21 / MySQL 9.x 不符时 README 明确报错 |
| NFR-08 安全配置 | 仓库密钥 0 命中；口令/密钥 0 硬编码；缺 `SFS_MASTER_KEY` 启动失败并输出 1 条明确错误 |

---

## 8. 目录、包与配置约定（P3/P4 落地）

### 8.1 包结构

```text
com.sfs
├── SfsApplication.java          # P2 唯一主类（≤10 行）
├── config/                      # SecurityConfig, WebConfig, JacksonConfig
├── controller/                  # AuthController, FileController, PermissionController, AdminController
├── service/                     # AuthService, FileService, PermissionService, AuditService
├── mapper/                      # UserMapper, FileMapper, PermissionMapper, AuditLogMapper（MyBatis）
├── entity/                      # User, FileRecord, FilePermission, AuditLog
├── dto/                         # 请求/响应对象；不暴露实体
├── security/                    # 会话、CSRF、限速、UserDetails
├── crypto/                      # AesGcmCipher, MasterKeyProvider, Sha256
├── storage/                     # StorageService, ContentTypeDetector, SafeFileName
└── audit/                       # AuditWriter, Masking
```

- 依赖方向单向；`controller` 不直接依赖 `mapper`；`storage`/`crypto` 不依赖 Web。
- 实体/字段名以本文件 §2 为准；测试只断言 HTTP 与磁盘行为，不依赖类名/方法名。

### 8.2 配置键

| 键 / 环境变量 | 必填 | 默认 | 说明 |
|---|---|---|---|
| `SFS_MASTER_KEY` | 是（P4 起） | 无 | Base64 32 字节；只读环境变量 |
| `SFS_STORAGE_ROOT` | 否 | `./storage` | 存储根；映射 `sfs.storage.root` |
| `SPRING_DATASOURCE_URL` | 是（P3 起） | 无 | 例：`jdbc:mysql://localhost:3306/secure_file_db` |
| `SPRING_DATASOURCE_USERNAME` | 是 | 无 | `sfs_app` |
| `SPRING_DATASOURCE_PASSWORD` | 是 | 无 | 由 `db/00-init.sql` 随机生成，人工保存 |
| `sfs.bootstrap-admin.username` | 否 | 无 | 初始管理员用户名；也可用 `SFS_BOOTSTRAP_ADMIN_USERNAME` |
| `sfs.bootstrap-admin.password` | 否 | 无 | 仅首次启动创建；生产用环境变量；测试用运行时生成值 |

### 8.3 初始管理员供给（部署动作，非业务接口）

- 启动时若 `sfs.bootstrap-admin.username` 与 `sfs.bootstrap-admin.password` 均非空，且该用户名不存在：
  - 校验用户名/口令格式；
  - 以 BCrypt cost 10 创建 `role=ADMIN, status=ACTIVE`；
  - 不写明文密码到日志/审计；
  - 创建后建议从环境移除该口令。
- 若未配置：系统没有管理员，管理端对所有用户 403；不影响普通文件功能。
- 生产禁止把该口令写入 `application.yml`/仓库；P4 实现时只在内存中使用。

---

## 9. 验收与自检

### 9.1 P2 验收命令

```bash
./tools/mvn -q test
# 期望：编译成功；测试实际执行；失败数 = 骨架 @Test 总数（当前接口未实现，返回 404/401）
```

```bash
# 规格与 SQL 的 DDL 一致性（人工/脚本）
# 抽取 docs/10-spec.md 的 CREATE TABLE 与 db/V1__create_core_tables.sql 对比
```

### 9.2 本阶段自检清单

| # | 检查 | 通过标准 |
|---|---|---|
| 1 | 4 张表 DDL | users/files/file_permissions/audit_logs 均在 §2.2 与 `db/V1__` |
| 2 | 接口表 | 方法/路径/入参/出参/权限/错误码 6 列齐全 |
| 3 | 403/404 | 非所有者"无权/不存在"同为 403 且响应体一致（§3.3） |
| 4 | 加密 | AES-256-GCM、96 位 nonce、128 位 tag、`nonce\|\|ciphertext\|\|tag`、新 nonce、env 密钥、下载前 SHA |
| 5 | 日志 | 白名单字段、打码值、禁止值齐全（§5） |
| 6 | R 映射 | 附录 A 34 行，R-01…R-34 一条不漏、无空行 |
| 7 | NFR-01 | 20 会话 = 5+5+10 线程、600 s、参数可执行（§7.1） |
| 8 | 数字 | 10 MB / 20 条每页 / 5 次 / 5 分钟 / 30 分钟 / 1000 次 与 intent 一致 |
| 9 | SQL | `db/V1__` 头部含用途/执行命令/回滚 SQL；与 §2.2 逐字段一致 |
| 10 | 密钥 | 仓库与文档 0 处密钥/口令字面量（人工 grep 确认） |

### 9.3 待人工授权（不阻塞 P2 文档/测试）

| # | 事项 | 状态 |
|---|---|---|
| 1 | 在 MySQL 客户端执行 `db/V1__create_core_tables.sql` | **待用户明确授权**；本会话未执行 |
| 2 | 生成 `SFS_MASTER_KEY`（32 字节 Base64）并注入环境变量 | **待用户执行**；本会话不生成、不写入 |
| 3 | 任何超出 P2 依赖清单的依赖 | **待用户批准**；P2 未新增 |

---

## 附录 A：R-01…R-34 → 承载接口 / 表字段映射（34 行，无空行）

| 需求 | 需求摘要 | 承载接口 | 表 / 字段 | 用例 |
|---|---|---|---|---|
| R-01 | 注册账号（用户名 4–32、口令 ≥8 含字母数字） | `POST /api/auth/register` | `users.username`, `users.password_hash`, `users.role`, `users.status` | TC-R01 |
| R-02 | 登录成功/失败统一提示 | `POST /api/auth/login` | `users.password_hash`, `users.status` | TC-R02 |
| R-03 | 口令只存 BCrypt | （无独立接口；注册/改密/登录内部） | `users.password_hash` | TC-R03 |
| R-04 | 连续 5 次失败锁定 5 分钟 | `POST /api/auth/login` | `users.failed_attempts`, `users.locked_until` | TC-R04 |
| R-05 | 退出后会话立即失效 | `POST /api/auth/logout` | 会话（无表）；`audit_logs.action=LOGOUT` | TC-R05 |
| R-06 | 改密需旧口令，成功后全会话失效 | `PUT /api/auth/password` | `users.password_hash`, `users.updated_at` | TC-R06 |
| R-07 | 管理员启停账户，下次请求生效 | `PATCH /api/admin/users/{id}/status` | `users.status` | TC-R07 |
| R-08 | 未登录不能访问文件/授权/审计 | 全部 `/api/**` 与页面路由 | 会话；`users.status` | TC-R08 |
| R-09 | 上传上限 10 MB | `POST /api/files` | `files.size_bytes` CHECK 1..10485760 | TC-R09 |
| R-10 | 8 类白名单 + 内容识别 | `POST /api/files` | `files.mime_type`, `files.original_name` | TC-R10 |
| R-11 | 存储隔离 + 随机名 | `POST /api/files`；`GET /api/files/{id}/content` | `files.storage_key` | TC-R11 |
| R-12 | 列表只含本人/被授权，20 条每页倒序 | `GET /api/files` | `files.owner_id`, `files.created_at`；`file_permissions.file_id,grantee_id,revoked_at,expires_at` | TC-R12 |
| R-13 | 下载内容逐字节一致 | `GET /api/files/{id}/content` | `files.storage_key`, `files.size_bytes`, `files.sha256`, `files.nonce` | TC-R13 |
| R-14 | 仅所有者可删除，删除后不可检索 | `DELETE /api/files/{id}` | `files.owner_id`；`file_permissions` 级联 | TC-R14 |
| R-15 | 元信息 5 项，不暴露路径/密钥 | `GET /api/files/{id}` | `files.original_name,size_bytes,mime_type,created_at,owner_id` | TC-R15 |
| R-16 | 路径穿越/绝对路径/空字节拒绝 | `POST /api/files` | `files.original_name`, `files.storage_key` | TC-R16 |
| R-17 | 同名上传不覆盖 | `POST /api/files` | `files.storage_key` UNIQUE, `files.original_name` | TC-R17 |
| R-18 | 对象级授权，越权不泄露存在性 | `GET/DELETE /api/files/{id}`、`GET /api/files/{id}/content` | `files.owner_id`；`file_permissions.file_id,grantee_id,permission,expires_at,revoked_at` | TC-R18 |
| R-19 | 所有者/管理员授权，接收者不能转授 | `POST /api/files/{id}/permissions` | `file_permissions.file_id,grantee_id,granted_by,permission` | TC-R19 |
| R-20 | 撤销授权立即生效 | `DELETE /api/files/{id}/permissions/{granteeId}` | `file_permissions.revoked_at` | TC-R20 |
| R-21 | 授权可设过期时间 | `POST /api/files/{id}/permissions` | `file_permissions.expires_at` | TC-R21 |
| R-22 | 普通用户不能进管理端；管理员不能读明文 | `/api/admin/**`；`GET /api/files/{id}/content` | `users.role`, `users.status`；`audit_logs` | TC-R22 |
| R-23 | AES-GCM 加密落盘，密钥分离 | `POST /api/files`；`GET /api/files/{id}/content` | `files.nonce`, `files.storage_key` | TC-R23 |
| R-24 | 每次加密新 nonce，随密文保存 | `POST /api/files` | `files.nonce` | TC-R24 |
| R-25 | 主密钥只从环境变量读，缺失启动失败 | 启动流程 | 无表（`SFS_MASTER_KEY` 环境变量） | TC-R25 |
| R-26 | SHA-256 下载前校验，失败拒绝并审计 | `GET /api/files/{id}/content` | `files.sha256`, `files.size_bytes`；`audit_logs.action=INTEGRITY_FAILURE` | TC-R26 |
| R-27 | 日志/异常页/响应不含口令/Token/密钥/正文 | 全部接口与错误处理 | `audit_logs` 白名单列；`reason_code` 白名单 | TC-R27 |
| R-28 | SQL 参数绑定；动态标识符白名单 | 全部数据访问 | `users/files/file_permissions/audit_logs` 所有查询 | TC-R28 |
| R-29 | 动态输出按上下文编码 | 页面与 JSON 响应 | `files.original_name`；`audit_logs.actor_name,user_agent` | TC-R29 |
| R-30 | 状态变更校验 CSRF，Cookie SameSite | 所有 POST/PUT/PATCH/DELETE | 会话（无表） | TC-R30 |
| R-31 | Cookie HttpOnly/SameSite + 三类安全头 | 全部响应 | 会话（无表） | TC-R31 |
| R-32 | 登录换会话标识；空闲 30 分钟失效 | `POST /api/auth/login`；全部受保护接口 | 会话（无表） | TC-R32 |
| R-33 | 7 类安全事件审计，5 要素齐全 | 登录/文件/授权/管理接口 | `audit_logs.actor_id,actor_name,action,resource_type,resource_id,result,source_ip,created_at` | TC-R33 |
| R-34 | 审计仅管理员可查，查询本身留痕 | `GET /api/admin/audit-logs` | `audit_logs` + `action=AUDIT_QUERY` | TC-R34 |

## 附录 B：S-01…S-13 → 控制点 / 用例映射

| 威胁 | 控制点 | 主要接口/字段 | 用例 |
|---|---|---|---|
| S-01 口令可还原 | BCrypt cost 10；不记录哈希 | `users.password_hash` | TC-R03、TC-S01 |
| S-02 SQL 注入 | `#{}` 参数绑定；无动态标识符 | 全部查询 | TC-R28、TC-S02 |
| S-03 存储型 XSS | `th:text`、JSON、CSP | `files.original_name` | TC-R29、TC-S03 |
| S-04 CSRF | 全状态变更令牌 + SameSite | 会话 | TC-R30、TC-S04 |
| S-05 越权/IDOR | service 层对象级授权；403 统一 | `files.owner_id`、`file_permissions` | TC-R18、TC-S05 |
| S-06 恶意上传 | 扩展名白名单 + 内容识别 + 大小/文件名校验 | `files.mime_type,size_bytes,original_name` | TC-R09/R10/R11/R16、TC-S06 |
| S-07 明文落盘 | AES-256-GCM；明文不落盘 | `files.nonce,storage_key` | TC-R23、TC-S07 |
| S-08 篡改仍可下载 | GCM tag + SHA-256 下载前校验 | `files.sha256` | TC-R26、TC-S08 |
| S-09 会话重放/固定 | 退出失效、登录换 id、30 分钟空闲 | 会话 | TC-R05/R31/R32、TC-S09 |
| S-10 审计缺失/含敏感信息 | 审计白名单 + 管理员查询 + 查询留痕 | `audit_logs` | TC-R33/R34/R27、TC-S10 |
| S-11 暴力破解/枚举 | 5 次/5 分钟；两类失败同响应；不存在也计数 | `users.failed_attempts,locked_until` | TC-R02/R04、TC-S11 |
| S-12 路径穿越 | 拒绝路径语义文件名；存储根校验 | `files.original_name,storage_key` | TC-R16、TC-S12 |
| S-13 密钥/配置泄露 | 环境变量密钥；日志/错误页脱敏 | `SFS_MASTER_KEY`（无表） | TC-R25/R27/R31、TC-S13 |

## 附录 C：DDL 与 SQL 一致性检查

`docs/10-spec.md` §2.2 的 `CREATE TABLE` 语句与 `db/V1__create_core_tables.sql` 必须逐字段一致。建议检查方法：

```bash
# 1) 抽取 10-spec 中 SQL 代码块（§2.2）与 db/V1 的 CREATE TABLE 部分
# 2) 统一去掉注释与多余空白后 diff；0 差异为通过
# 3) 逐项核对：列名、类型、NULL、默认值、CHECK、UNIQUE、FK、索引、引擎、字符集
```

当前已在 P2 自检中执行（见 `docs/30-ai-log.md` 与 `docs/00-progress.md` §2 会话记录）。

## 附录 D：精确错误正文常量

```text
401 UNAUTHENTICATED      {"code":"UNAUTHENTICATED","message":"未登录或会话已失效"}
401 AUTHENTICATION_FAILED{"code":"AUTHENTICATION_FAILED","message":"用户名或口令错误"}
403 FORBIDDEN (file)     {"code":"FORBIDDEN","message":"文件不存在或无权访问"}
403 FORBIDDEN (admin)    {"code":"FORBIDDEN","message":"拒绝访问"}
404 NOT_FOUND            {"code":"NOT_FOUND","message":"资源不存在"}
409 INTEGRITY_FAILURE    {"code":"INTEGRITY_FAILURE","message":"文件完整性校验失败"}
413 PAYLOAD_TOO_LARGE    {"code":"PAYLOAD_TOO_LARGE","message":"文件超过 10 MB 限制"}
429 ACCOUNT_LOCKED       {"code":"ACCOUNT_LOCKED","message":"账户已锁定，请 5 分钟后再试"}
500 INTERNAL_ERROR       {"code":"INTERNAL_ERROR","message":"服务器内部错误"}
```

> 文件级 403 的两种输入（他人存在的 id / 随机不存在 id）必须产生**完全相同的字节序列**；测试用 `getContentAsString()` 逐字节比较。

> 未知路由口径（CR-002，A1=A）：非 API 未知路由已登录 → 403 `{"code":"FORBIDDEN","message":"拒绝访问"}`，未登录 → 302 `/login`；API 未知路由已登录 → 404 `{"code":"NOT_FOUND","message":"资源不存在"}`，未登录 → 401。任何未知路由响应都不含对象字节、存储路径、原始文件名或文件 id。

## 附录 E：P2 明确未决 / 待授权

| # | 事项 | 说明 |
|---|---|---|
| E-1 | 执行 `db/V1__create_core_tables.sql` | 默认由用户在 MySQL 客户端执行；会话内执行需明确授权 |
| E-2 | 生成 `SFS_MASTER_KEY` | P3/P4 密钥落地时由用户生成（32 字节 Base64），不得由 AI 生成/写入 |
| E-3 | 依赖新增 | P2 只加 3 个已批准依赖；P3 的 security/thymeleaf/mybatis/mysql-connector-j 另行批准 |
| E-4 | 初始管理员口令 | 部署时由用户注入环境变量；P4 实现供给逻辑，P2 不生成任何口令 |
| E-5 | `/health` | P3 加入；NFR-05 的 200 校验依赖它 |

---

**规格结束。** 实现者按 §2 → §3 → §4 → §5 → §6 → §7 的顺序落地；任何偏离先改本文件并升版本，再改代码与测试。
