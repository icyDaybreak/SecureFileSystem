# NFR-01 20 并发 10 分钟基线

- 判据：docs/10-spec.md §7.1/§7.3；TC 性能项
- 结论：**通过**（5xx=0，失败率 0%，p95 全部远低于 NFR-02 阈值）

## 环境

| 项 | 值 |
| --- | --- |
| 时间 | 2026-11-28 19:44:41 – 19:54:41（600 s，无预热） |
| 主机 | Windows 11（10.0.26200），本机独占 |
| JDK | Temurin 21.0.13.1+2 LTS |
| Spring Boot | 3.5.16 |
| MySQL | 9.6（127.0.0.1:3306，同机） |
| 应用 | `target/secure-file-system-0.1.0-SNAPSHOT.jar`，端口 18091，`--sfs.storage.root=target/p5-storage` |
| JVM 参数 | `-Dfile.encoding=UTF-8`（未显式设堆；JDK 21 默认 G1 + 默认堆≈1/4 物理内存，不小于规格建议的 512m/1024m） |
| 连接池 | Hikari maximum-pool-size=20，minimum-idle=5，connection-timeout=3000 ms |
| Tomcat | max-threads=50，min-spare=20，accept-count=100，max-connections=200 |
| 磁盘可用 | 91 GB（D:） |
| 负载生成 | `tools/bench/loadgen.py --mode nfr01 --duration 600`，Python 标准库，20 个 OS 线程、20 个独立 JSESSIONID |

## 负载模型

- 线程分工：0–4 上传（5），5–9 下载（5），10–19 浏览（10），与规格一致。
- 上传体积：1 MB×50% / 5 MB×30% / 10 MB×20%（`random.choices`），均值≈3.5 MB；每线程 5–10 s 思考。
- 下载：2–5 s 间隔，下载本线程最近一次上传；浏览：2–5 s 间隔，`GET /api/files?page=0`。
- 20 线程同时起跑（每线程自登录、取 CSRF 后进入同一 barrier）。

## 结果（2965 请求）

| 指标 | 上传 | 下载 | 浏览 | 合计 |
| --- | --- | --- | --- | --- |
| 请求数 | 400 | 843 | 1722 | **2965** |
| 2xx | 400 | 843 | 1722 | 2965 |
| 5xx | 0 | 0 | 0 | **0** |
| 传输错误 | 0 | 0 | 0 | 0 |
| 失败率 | 0% | 0% | 0% | **0.00%** |
| p50 (ms) | 77.9 | 77.8 | 5.6 | — |
| p95 (ms) | 210.5 | 198.8 | 8.9 | — |

- 吞吐：≈4.9 请求/s；上传吞吐≈1.4 GB/10 min（混合体积）。
- p95 取最近秩：`sorted[ceil(0.95*n)-1]`。

## 判定

| 门槛 | 要求 | 实测 | 结论 |
| --- | --- | --- | --- |
| HTTP 5xx | = 0 | 0 | ✅ |
| 失败率（非 2xx） | ≤ 1% | 0.00% | ✅ |
| 20 并发/600 s | 完成 | 2965 请求 | ✅ |

## 证据

- 逐请求 CSV：`docs/evidence/P5-nfr01-requests.csv`（2965 行 + 表头；列 `ts,thread,op,status,latency_ms,bytes`）
- 汇总 JSON：`docs/evidence/raw/P5-nfr01-summary.json`
- stderr：`docs/evidence/raw/P5-nfr01-stderr.txt`（空）
- 生成器：`tools/bench/loadgen.py`

## 说明与边界

- 单机回环、单实例、空库起步；未覆盖多实例/网络抖动/冷缓存。
- Redis/外部存储未引入（P5 允许范围外），结论仅对本机部署成立。
- 压测产生的 1.4 GB 对象与测试账号在收尾清理（F-5 二次清理）中删除。
