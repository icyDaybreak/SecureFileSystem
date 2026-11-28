# NFR-02 关键路径 p95

- 判据：docs/10-spec.md §7.4
- 结论：**三项全部达标**（余量 3.6×–128×）

## 环境

同 `docs/evidence/P5-nfr01-summary.md`：同机、同 jar（端口 18091）、JDK 21.0.13.1、Boot 3.5.16、MySQL 9.6、Hikari 20 连接、Tomcat 50 线程。
测量时间 2026-11-28 19:55（NFR-01 结束后立即进行，冷缓存已被 NFR-01 预热）。

## 方法

`python tools/bench/loadgen.py --mode nfr02`：

- 列表：同一已登录会话顺序 100 次 `GET /api/files?page=0`；
- 登录：100 个新会话各自 `GET /api/auth/csrf` + `POST /api/auth/login`（BCrypt cost 10 全跑）；
- 10 MB 下载：先上传一个 10,485,760 B 的 PDF，再顺序 100 次 `GET /api/files/{id}/content`；
- p95 = 最近秩 `sorted[ceil(0.95*n)-1]`。

## 结果

| 路径 | 样本 | p50 (ms) | p95 (ms) | max (ms) | 状态码 | 门槛 | 结论 |
| --- | --- | --- | --- | --- | --- | --- | --- |
| 列表 `GET /api/files?page=0` | 100 | 4.78 | **6.23** | 18.8 | 200×100 | ≤ 800 ms | ✅ 128× 余量 |
| 登录 `POST /api/auth/login` | 100 | 126.8 | **146.3** | 155.6 | 200×100 | ≤ 1000 ms | ✅ 6.8× 余量 |
| 10 MB 下载 | 100 | 182.2 | **219.6** | 226.9 | 200×100 | ≤ 5 s | ✅ 22× 余量 |

## 判定

| 项 | 要求 | 实测 p95 | 结论 |
| --- | --- | --- | --- |
| 列表 | ≤ 800 ms | 6.2 ms | ✅ |
| 登录 | ≤ 1000 ms | 146.3 ms | ✅ |
| 10 MB 下载 | ≤ 5 s | 0.22 s | ✅ |

## 证据

- 原始 JSON：`docs/evidence/raw/P5-nfr02-summary.json`（含每项 p50/p95/max/codes）
- 生成器：`tools/bench/loadgen.py --mode nfr02`

## 说明

- 登录 p95 146 ms 主要成本是 BCrypt cost 10（单次≈130 ms），与线程池无关；1000 ms 门槛余量充足。
- 10 MB 下载 220 ms ≈ 47 MB/s（回环 + 解密 + SHA-256 校验），远低于 5 s。
- NFR-03（1000 账号/5000 文件列表 p95≤1000 ms）未在本卡范围，未测。
