-- ============================================================================
-- Secure File System - database initialization (P0)
-- Generate only. DO NOT run this file from an AI session.
-- Run it as a MySQL administrator (root) after starting the MySQL96 service.
--
--   mysql -u root -p < db/00-init.sql
--
-- No real password is stored in this file: MySQL generates a random password
-- for 'sfs_app'@'localhost' and prints it once. Save it immediately to your
-- password manager, then inject it via the environment variable
-- SPRING_DATASOURCE_PASSWORD (never commit it).
--
-- Scope: database + application account only. Business tables (users, files,
-- file_permissions, audit_logs) are created in later phases.
-- ============================================================================

CREATE DATABASE IF NOT EXISTS secure_file_db
  DEFAULT CHARACTER SET utf8mb4
  DEFAULT COLLATE utf8mb4_0900_ai_ci;

-- Application account (MySQL 9.x default plugin: caching_sha2_password).
-- RANDOM PASSWORD: the server prints the generated password in the result set.
CREATE USER IF NOT EXISTS 'sfs_app'@'localhost'
  IDENTIFIED WITH caching_sha2_password BY RANDOM PASSWORD;

-- Least privilege on this schema only; includes DDL needed by later migrations.
-- For production, split into an app account (DML) and a migration account (DDL).
GRANT SELECT, INSERT, UPDATE, DELETE,
      CREATE, ALTER, DROP, INDEX, REFERENCES
  ON secure_file_db.* TO 'sfs_app'@'localhost';

FLUSH PRIVILEGES;

-- Verification (run later as the application account; expected result: 1):
--   mysql -u sfs_app -p -e "SELECT 1"
-- Or check the account exists (as root):
--   SELECT user, host, plugin FROM mysql.user WHERE user = 'sfs_app';
