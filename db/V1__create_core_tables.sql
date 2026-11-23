-- ============================================================================
-- V1__create_core_tables.sql
--
-- 用途 / Purpose:
--   Create the four P2 core business tables for the Secure File System:
--   users, files, file_permissions, audit_logs. This migration contains
--   structure only: no seed rows, no passwords, no key material.
--
-- 执行命令 / Execute (as the application account, after db/00-init.sql):
--   mysql --default-character-set=utf8mb4 -u sfs_app -p secure_file_db < db/V1__create_core_tables.sql
--   (PowerShell: Get-Content db\V1__create_core_tables.sql -Raw |
--                mysql --default-character-set=utf8mb4 -u sfs_app -p secure_file_db)
--
-- 回滚 SQL / Rollback (reverse creation order; destroys all four tables):
--   DROP TABLE IF EXISTS audit_logs;
--   DROP TABLE IF EXISTS file_permissions;
--   DROP TABLE IF EXISTS files;
--   DROP TABLE IF EXISTS users;
--
-- 约束 / Rules:
--   * db/README.md R1-R5 apply: this file is append-only once executed.
--   * Field-for-field identical to docs/10-spec.md section 2.2 (DDL).
--   * Never put real passwords or SFS_MASTER_KEY material in this file.
-- ============================================================================

SET NAMES utf8mb4;

-- ----------------------------------------------------------------------------
-- 1. users: accounts, BCrypt password hashes, role, lockout counters.
-- ----------------------------------------------------------------------------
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

-- ----------------------------------------------------------------------------
-- 2. files: metadata only. storage_key is the logical object key; the real
--    disk path is derived by the storage layer and never stored or exposed.
-- ----------------------------------------------------------------------------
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

-- ----------------------------------------------------------------------------
-- 3. file_permissions: one active/revoked grant per (file, grantee).
--    DOWNLOAD implies VIEW; VIEW alone cannot download.
-- ----------------------------------------------------------------------------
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

-- ----------------------------------------------------------------------------
-- 4. audit_logs: append-only security events. Only whitelisted, bounded
--    columns exist by design; no free-text detail column is provided.
-- ----------------------------------------------------------------------------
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

-- End of V1.
