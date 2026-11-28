# F-6 八条加密测试点落地矩阵

- 来源：docs/00-progress.md §2.3（前次遗留）
- 结论：**8/8 已落地**，全部为自动化 JUnit（无“未测”），命令见文末

| # | 测试点 | 自动化位置 | 断言要点 | 证据 |
| --- | --- | --- | --- | --- |
| 1 | 对象前 12B = `files.nonce`；长度 = 明文 + 28；前 16B ≠ `%PDF` | `CleanupCCryptoAcceptanceTest#c01StoredNonceMatchesDatabase` | 读盘比对 nonce 列、长度差 28、PDF 魔数不可见 | surefire XML + `docs/evidence/raw/S-07-encryption.txt` |
| 2 | nonce / 中段 / GCM tag 各篡改 1B → 全部 409、0 明文 | `CleanupCCryptoAcceptanceTest#c02TamperingAtThreePositions` | 三个位置分别 409，body 无明文 | `docs/evidence/raw/S-08-integrity.txt` |
| 3 | 改 `sha256`、`size_bytes` → 409；恢复 → 200 | `CleanupCCryptoAcceptanceTest#c03DigestAndLengthBranches` | 两个分支各自 409，恢复后 200 | surefire XML |
| 4 | 删对象 → 500 固定体、无路径 | `CleanupCCryptoAcceptanceTest#c04MissingObjectIsFixed500` | 500 + INTERNAL_ERROR，body 无路径/栈 | surefire XML |
| 5 | 密钥矩阵 5 类非法值 → exit 1 + 冻结消息恰 1 次 | `CleanupCCryptoAcceptanceTest#c05MasterKeyMatrix`、`#c05ProcessStartupFailsWithSingleFrozenMessage` | 5 个子进程退出码/日志行数 | `docs/reviews/evidence/P4-cleanup-C-fix/default/summary.tsv` |
| 6 | 真实 10 MB 边界（10 MB 201 / +1 413） | `CleanupCRealHttpAcceptanceTest`（RANDOM_PORT 真 HTTP） | 10,485,760 → 201；10,485,761 → 413 | `docs/evidence/raw/S-06-upload-matrix.txt` |
| 7 | 脱敏回归：日志/响应 0 密钥/口令/storageKey/标记 | `CleanupCCryptoAcceptanceTest#c07NoSensitiveMaterialInLogsOrErrorBodies` | 全量日志与错误体反查 | `docs/evidence/raw/S-13-secrets.txt` |
| 8 | nonce 唯一性 1000 次 | `CleanupCCryptoAcceptanceTest#c08NonceUniqueness1000` | 1000 次上传 nonce 集合 size=1000 | surefire XML |

## 复跑命令

```bash
set -a; . target/test-env.sh; set +a
MSYS_NO_PATHCONV=1 cmd.exe /c "tools\\mvn.cmd -q -Dtest=CleanupCCryptoAcceptanceTest,CleanupCRealHttpAcceptanceTest test"
```
