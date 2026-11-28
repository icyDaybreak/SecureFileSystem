# F-5 共享测试库与存储清理（P5 收尾复核）

- 来源：docs/00-progress.md §2.4 F-5；P5 卡 "P5-0b"
- 结论：**通过（二次清理）**——四表归零、对象目录归零、AUTO_INCREMENT 重置

## 背景

上一会话的 `720de88` 已做过一次清理（3481 用户 / 3205 文件 / 228 授权 / 11403 审计 → 0）。
P5 施工期间全量测试与渗透探测都跑在同一个共享库上，又累积出一批数据；
按“最后一次全量测试之后再清”的约定，在 P5 收尾执行第二次清理。

## 清理前（2026-11-28 19:58，最后一次全量测试 89/89 绿之后）

```text
users=265  files=710  file_permissions=12  audit_logs=4882
storage/objects 文件=0（业务根）
target/p5-storage 对象=461（P5 实验库，≈1.4 GB 压测产物）
target/test-storage = 0（测试 @BeforeEach 已自清）
```

## 做法（命令原文，口令经环境注入，不回显）

```bash
set -a; . target/test-env.sh; set +a; export MYSQL_PWD="$SPRING_DATASOURCE_PASSWORD"
MYSQL='/c/Program Files/MySQL/MySQL Server 9.6/bin/mysql.exe'

"$MYSQL" -h127.0.0.1 -usfs_app secure_file_db -e "
  DELETE FROM audit_logs;
  DELETE FROM file_permissions;
  DELETE FROM files;
  DELETE FROM users;
  ALTER TABLE audit_logs AUTO_INCREMENT=1;
  ALTER TABLE file_permissions AUTO_INCREMENT=1;
  ALTER TABLE files AUTO_INCREMENT=1;
  ALTER TABLE users AUTO_INCREMENT=1;"

rm -rf target/p5-storage target/test-storage target/p5-lab
```

删除顺序遵循外键：`audit_logs` → `file_permissions` → `files` → `users`。

## 清理后

```text
users=0  files=0  file_permissions=0  audit_logs=0
storage/objects=0  target/p5-storage 已删除  target/test-storage 已删除
磁盘可用：91 GB -> 93 GB（回收 ≈2 GB）
```

## 影响与后续

- `users` 清空后 **不存在任何 ADMIN**：下一个会话启动前必须设置
  `SFS_BOOTSTRAP_ADMIN_USERNAME` / `SFS_BOOTSTRAP_ADMIN_PASSWORD` 让 `BootstrapAdminInitializer` 建管理员，
  否则管理端 403。此约束已写入 00-progress §0。
- 审计表清空意味着 P5 的审计样本只在 `docs/evidence/raw/` 与本目录留档，不在库里。

## 证据

- 本文件 + 终端输出（before/after 计数）
- 上一轮：commit `720de88`（3481/3205/228/11403 → 0）
