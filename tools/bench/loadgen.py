#!/usr/bin/env python3
"""P5 load / latency generator (NFR-01, NFR-02).

Stdlib only (no third-party deps). Runs against a real jar on a loopback port.

  NFR-01 (default): 20 independent sessions, 5 upload + 5 download + 10 browse,
  600 s, 1 MB / 5 MB / 10 MB payload mix, think time per the spec. Writes one
  CSV row per request: ts,thread,op,status,latency_ms,bytes.

  --mode nfr02: 100 list reads, 100 logins, 100 10 MB downloads (p95 only).

Usage:
  python tools/bench/loadgen.py --base http://127.0.0.1:18091 \
      --mode nfr01 --duration 600 --out docs/evidence/P5-nfr01-requests.csv
"""
import argparse
import csv
import http.client
import json
import os
import random
import statistics
import sys
import threading
import time
import urllib.parse
from datetime import datetime, timezone

BOUNDARY = "----sfsP5Boundary7d3f"


def pct(values, q):
    """Nearest-rank percentile (spec: sorted[ceil(q*N)])."""
    if not values:
        return None
    s = sorted(values)
    import math
    idx = max(0, math.ceil(q * len(s)) - 1)
    return s[idx]


class Session:
    def __init__(self, base, timeout=120):
        u = urllib.parse.urlparse(base)
        self.host, self.port = u.hostname, u.port or 80
        self.timeout = timeout
        self.cookie = None
        self.conn = None
        self.csrf = None

    def _connect(self):
        return http.client.HTTPConnection(self.host, self.port, timeout=self.timeout)

    def request(self, method, path, body=None, headers=None, raw=False):
        h = {"Connection": "keep-alive", "User-Agent": "sfs-p5-loadgen/1.0"}
        if self.cookie:
            h["Cookie"] = self.cookie
        if headers:
            h.update(headers)
        for attempt in (1, 2):
            try:
                if self.conn is None:
                    self.conn = self._connect()
                self.conn.request(method, path, body=body, headers=h)
                resp = self.conn.getresponse()
                data = resp.read()
                setc = resp.getheader("Set-Cookie")
                if setc and "JSESSIONID=" in setc:
                    self.cookie = "JSESSIONID=" + setc.split("JSESSIONID=")[1].split(";")[0]
                return resp.status, data, dict(resp.getheaders())
            except (http.client.HTTPException, OSError):
                try:
                    self.conn.close()
                except Exception:
                    pass
                self.conn = None
                if attempt == 2:
                    raise
        raise RuntimeError("unreachable")

    def get_csrf(self):
        st, data, _ = self.request("GET", "/api/auth/csrf")
        if st != 200:
            raise RuntimeError("csrf %s %s" % (st, data[:200]))
        self.csrf = json.loads(data)["token"]
        return self.csrf

    def post_json(self, path, obj):
        tok = self.csrf or self.get_csrf()
        st, data, _ = self.request("POST", path, body=json.dumps(obj).encode(),
                                   headers={"Content-Type": "application/json",
                                            "X-CSRF-TOKEN": tok})
        if st in (401, 403):
            # token rotated / session recreated: refresh once
            self.get_csrf()
            st, data, _ = self.request("POST", path, body=json.dumps(obj).encode(),
                                       headers={"Content-Type": "application/json",
                                                "X-CSRF-TOKEN": self.csrf})
        return st, data


def pdf_bytes(size, marker=b"NFR"):
    head = b"%PDF-1.7\n% " + marker + b"\n"
    return head + b"A" * max(0, size - len(head))


def multipart(name, payload, ctype="application/pdf"):
    b = BOUNDARY.encode()
    body = (b"--" + b + b"\r\n"
            b'Content-Disposition: form-data; name="file"; filename="' + name.encode() + b'"\r\n'
            b"Content-Type: " + ctype.encode() + b"\r\n\r\n" + payload + b"\r\n"
            b"--" + b + b"--\r\n")
    return body, {"Content-Type": "multipart/form-data; boundary=" + BOUNDARY}


def now_iso():
    return datetime.now(timezone.utc).astimezone().isoformat(timespec="milliseconds")


def csv_writer(path):
    f = open(path, "w", newline="", encoding="utf-8")
    w = csv.writer(f)
    w.writerow(["ts", "thread", "op", "status", "latency_ms", "bytes"])
    return f, w


def login(base, user, password, retries=5):
    s = Session(base)
    for i in range(retries):
        try:
            s.get_csrf()
            st, data = s.post_json("/api/auth/login", {"username": user, "password": password})
            if st == 200:
                return s
            if st == 429:
                time.sleep(5)
                continue
            raise RuntimeError("login %s %s" % (st, data[:200]))
        except Exception as e:
            if i == retries - 1:
                raise
            time.sleep(1)
    raise RuntimeError("login failed")


def ensure_user(base, user, password):
    s = Session(base)
    s.get_csrf()
    st, data = s.post_json("/api/auth/register", {"username": user, "password": password})
    if st not in (201, 400):
        raise RuntimeError("register %s %s" % (st, data[:200]))


def nfr01(args):
    ensure_user(args.base, args.user, args.password)
    stop_at = time.time() + args.warmup + args.duration
    start_at = time.time() + args.warmup
    f, w = csv_writer(args.out)
    lock = threading.Lock()
    counters = {"ok": 0, "fail": 0, "5xx": 0, "err": 0}
    lat = {}

    def record(thread, op, status, ms, nbytes):
        with lock:
            w.writerow([now_iso(), thread, op, status, "%.1f" % ms, nbytes])
            lat.setdefault(op, []).append(ms)
            if status == 0:
                counters["err"] += 1
                counters["fail"] += 1
            elif status >= 500:
                counters["5xx"] += 1
                counters["fail"] += 1
            elif status >= 400:
                counters["fail"] += 1
            else:
                counters["ok"] += 1

    def worker(tid):
        op = "upload" if tid < 5 else ("download" if tid < 10 else "browse")
        rnd = random.Random(1000 + tid)
        session = login(args.base, args.user, args.password)
        my_files = []
        # one seed upload per download thread so it always has a file of its own
        if op == "download":
            for _ in range(2):
                size = rnd.choice([1, 5, 10]) * 1024 * 1024
                body, hdr = multipart("seed-%d.pdf" % tid, pdf_bytes(size))
                hdr["X-CSRF-TOKEN"] = session.csrf or session.get_csrf()
                st, data, _ = session.request("POST", "/api/files", body=body, headers=hdr)
                if st == 201:
                    my_files.append(json.loads(data)["id"])
        while time.time() < stop_at:
            if time.time() < start_at:
                time.sleep(0.2)
                continue
            if op == "upload":
                size = rnd.choices([1, 5, 10], weights=[50, 30, 20])[0] * 1024 * 1024
                body, hdr = multipart("load-%d-%d.pdf" % (tid, rnd.randrange(1 << 30)), pdf_bytes(size))
                hdr["X-CSRF-TOKEN"] = session.csrf or session.get_csrf()
                t0 = time.time()
                try:
                    st, data, _ = session.request("POST", "/api/files", body=body, headers=hdr)
                except Exception:
                    record(tid, op, 0, (time.time() - t0) * 1000, 0)
                    session = login(args.base, args.user, args.password)
                    continue
                ms = (time.time() - t0) * 1000
                record(tid, op, st, ms, size)
                if st == 201:
                    my_files.append(json.loads(data)["id"])
                    if len(my_files) > 3:
                        my_files.pop(0)
                time.sleep(rnd.uniform(5, 10))
            elif op == "download":
                if not my_files:
                    time.sleep(1)
                    continue
                fid = rnd.choice(my_files)
                t0 = time.time()
                try:
                    st, data, _ = session.request("GET", "/api/files/%d/content" % fid)
                except Exception:
                    record(tid, op, 0, (time.time() - t0) * 1000, 0)
                    session = login(args.base, args.user, args.password)
                    continue
                ms = (time.time() - t0) * 1000
                record(tid, op, st, ms, len(data))
                time.sleep(rnd.uniform(2, 5))
            else:
                t0 = time.time()
                try:
                    st, data, _ = session.request("GET", "/api/files?page=0")
                except Exception:
                    record(tid, op, 0, (time.time() - t0) * 1000, 0)
                    session = login(args.base, args.user, args.password)
                    continue
                ms = (time.time() - t0) * 1000
                record(tid, op, st, ms, len(data))
                time.sleep(rnd.uniform(2, 5))

    threads = [threading.Thread(target=worker, args=(i,), name="t%02d" % i) for i in range(args.threads)]
    for t in threads:
        t.start()
    for t in threads:
        t.join()
    f.close()

    total = sum(counters.values())
    summary = {
        "mode": "nfr01",
        "duration_s": args.duration,
        "warmup_s": args.warmup,
        "threads": args.threads,
        "requests": total,
        "ok": counters["ok"],
        "fail": counters["fail"],
        "http_5xx": counters["5xx"],
        "transport_errors": counters["err"],
        "fail_rate": (counters["fail"] / total) if total else None,
        "p95_ms": {k: pct(v, 0.95) for k, v in lat.items()},
        "p50_ms": {k: pct(v, 0.50) for k, v in lat.items()},
        "counts": {k: len(v) for k, v in lat.items()},
    }
    print(json.dumps(summary, indent=2))
    return summary


def nfr02(args):
    ensure_user(args.base, args.user, args.password)
    # a 10 MB file for the download measurement
    up = login(args.base, args.user, args.password)
    body, hdr = multipart("nfr02-10mb.pdf", pdf_bytes(10 * 1024 * 1024))
    hdr["X-CSRF-TOKEN"] = up.csrf
    st, data, _ = up.request("POST", "/api/files", body=body, headers=hdr)
    if st != 201:
        raise RuntimeError("10MB upload -> %s %s" % (st, data[:200]))
    big_id = json.loads(data)["id"]

    s = login(args.base, args.user, args.password)
    out = {}

    def measure(name, fn, n=100):
        vals, deltas = [], []
        for _ in range(n):
            t0 = time.time()
            st, data = fn()
            ms = (time.time() - t0) * 1000
            vals.append(ms)
            deltas.append(st)
        out[name] = {"n": n, "p50_ms": pct(vals, .5), "p95_ms": pct(vals, .95),
                     "max_ms": max(vals), "codes": sorted(set(deltas))}
        print(name, json.dumps(out[name]))

    measure("list", lambda: s.request("GET", "/api/files?page=0")[:2], 100)
    measure("download_10mb", lambda: s.request("GET", "/api/files/%d/content" % big_id)[:2], 100)

    def do_login():
        t = Session(args.base)
        t.get_csrf()
        st, data = t.post_json("/api/auth/login", {"username": args.user, "password": args.password})
        return st, data
    # keep a fresh session for the remaining measurements
    measure("login", do_login, 100)
    print(json.dumps(out, indent=2))
    return out


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--base", default="http://127.0.0.1:18091")
    ap.add_argument("--mode", choices=["nfr01", "nfr02"], default="nfr01")
    ap.add_argument("--duration", type=int, default=600)
    ap.add_argument("--warmup", type=int, default=0)
    ap.add_argument("--threads", type=int, default=20)
    ap.add_argument("--user", default="loaduser")
    ap.add_argument("--password", default="Aa1loaduser_p5!")
    ap.add_argument("--out", default="docs/evidence/P5-nfr01-requests.csv")
    a = ap.parse_args()
    if a.mode == "nfr01":
        nfr01(a)
    else:
        nfr02(a)


if __name__ == "__main__":
    main()
