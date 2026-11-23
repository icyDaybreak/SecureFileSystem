# db/ 数据库脚本说明

> 规则来源：[CR-001 数据库脚本分层](../docs/changes/CR-001-数据库脚本分层.md)
> 一句话：**引导脚本用 root 跑一次、永不改；业务表用 `Vn__` 编号、只增不改。**

## 一、脚本清单

| 文件 | 类型 | 执行身份 | 状态 | 内容 |
|---|---|---|---|---|
| `00-init.sql` | 引导（bootstrap） | **root** | ✅ 已执行 | 建库 `secure_file_db`、建账号 `sfs_app`（随机口令）、授权 |
| `V1__create_core_tables.sql` | 迁移（migration） | `sfs_app` | ⏳ **P2 产出、待执行** | `users` / `files` / `file_permissions` / `audit_logs` |
| `V2__…` | 迁移 | `sfs_app` | ⏳ 以后需要时新增 | 按升级顺序追加 |

## 二、执行顺序（演示机全新库）

```bash
# 1) 引导（只需一次，需 root 口令）
mysql -u root -p < db/00-init.sql        # 屏幕会打印 sfs_app 的随机口令，立即保存

# 2) 迁移（按编号从小到大，用应用账号执行）
mysql -u sfs_app -p < db/V1__create_core_tables.sql

# 3) 校验
mysql -u sfs_app -p -e "SHOW TABLES FROM secure_file_db;"
```

## 三、铁律

| # | 规则 |
|---|---|
| R1 | `00-init.sql` 已执行，**永不修改**（改了就与已建库不一致） |
| R2 | 新表/改表一律新增 `Vn__动作描述.sql`，编号连续，不跳号 |
| R3 | **已执行过的 Vn 不许改**；要改就再开一个 Vn |
| R4 | 每个 Vn 头部注释写：用途 / 执行命令 / **回滚 SQL** |
| R5 | 口令、密钥一律不进本目录（`SFS_MASTER_KEY`、`SPRING_DATASOURCE_PASSWORD` 走环境变量） |

## 四、回滚示例（写在脚本头部）

```sql
-- V2__add_download_count.sql
-- 回滚：ALTER TABLE files DROP COLUMN download_count;
ALTER TABLE files ADD COLUMN download_count INT NOT NULL DEFAULT 0;
```
