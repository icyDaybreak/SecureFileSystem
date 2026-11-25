#!/usr/bin/env python3
"""Guided tour of the running Secure File System (HTTP only).

Start the app first in another window:  .\\tools\\run-dev.cmd
Then:                                   .\\tools\\demo-tour.cmd

Optional admin section:
    .\\tools\\demo-tour.cmd --admin-user <name> --admin-pass <pw>

Everything is printed to the console; no files are written to the repo except
one uploaded demo file inside the app's storage (ciphertext).
"""
import argparse
import http.cookiejar
import json
import os
import secrets
import sys
import time
import urllib.error
import urllib.request
import hashlib


class Client:
    def __init__(self, base):
        self.base = base
        self.jar = http.cookiejar.CookieJar()
        self.opener = urllib.request.build_opener(
            urllib.request.HTTPCookieProcessor(self.jar))

    def request(self, method, path, data=None, headers=None):
        req = urllib.request.Request(self.base + path, data=data, method=method)
        for k, v in (headers or {}).items():
            req.add_header(k, v)
        try:
            with self.opener.open(req, timeout=30) as r:
                return r.status, r.read(), dict(r.headers)
        except urllib.error.HTTPError as e:
            return e.code, e.read(), dict(e.headers)

    def json(self, method, path, payload, token=None):
        body = json.dumps(payload).encode()
        headers = {"Content-Type": "application/json"}
        if token:
            headers["X-CSRF-TOKEN"] = token
        return self.request(method, path, body, headers)

    def csrf(self):
        st, body, _ = self.request("GET", "/api/auth/csrf")
        return json.loads(body)["token"] if st == 200 else None


def multipart(field, filename, content_type, data):
    boundary = "----demo" + secrets.token_hex(8)
    head = (f"--{boundary}\r\n"
            f'Content-Disposition: form-data; name="{field}"; filename="{filename}"\r\n'
            f"Content-Type: {content_type}\r\n\r\n").encode()
    tail = f"\r\n--{boundary}--\r\n".encode()
    return head + data + tail, f"multipart/form-data; boundary={boundary}"


def main():
    ap = argparse.ArgumentParser()
    ap.add_argument("--base", default="http://127.0.0.1:8080")
    ap.add_argument("--admin-user", default="")
    ap.add_argument("--admin-pass", default="")
    args = ap.parse_args()

    results = []

    def check(name, ok, detail=""):
        results.append((name, ok))
        print(f"[{'PASS' if ok else 'FAIL'}] {name} {detail}")

    # 0) health
    anon = Client(args.base)
    try:
        st, body, _ = anon.request("GET", "/health")
    except Exception as e:
        print(f"cannot reach {args.base}: {e}")
        print("start the app first:  .\\tools\\run-dev.cmd")
        return 2
    check("app is up (/health)", st == 200, body.decode()[:40])

    suffix = secrets.token_hex(4)
    user_a, user_b = f"demo_a_{suffix}", f"demo_b_{suffix}"
    passwd = "Aa1" + secrets.token_hex(6)

    # 1) register two users
    a, b = Client(args.base), Client(args.base)
    ta, tb = a.csrf(), b.csrf()
    st, body, _ = a.json("POST", "/api/auth/register",
                         {"username": user_a, "password": passwd}, ta)
    check("register user A", st == 201, f"{user_a}")
    st, body, _ = b.json("POST", "/api/auth/register",
                         {"username": user_b, "password": passwd}, tb)
    check("register user B", st == 201, f"{user_b}")

    # 2) login A
    sid_before = {c.name: c.value for c in a.jar}
    st, body, _ = a.json("POST", "/api/auth/login",
                         {"username": user_a, "password": passwd}, ta)
    check("login A", st == 200)
    sid_after = {c.name: c.value for c in a.jar}
    check("session id rotated on login",
          sid_before.get("JSESSIONID") != sid_after.get("JSESSIONID"))

    # 3) upload with a marker, verify plaintext never hits disk
    marker = "DEMO-MARKER-" + secrets.token_hex(6)
    payload = ("%PDF-1.7\n% " + marker + "\n" + "A" * 2048).encode()
    body, ctype = multipart("file", "demo.pdf", "application/pdf", payload)
    st, resp, _ = a.request("POST", "/api/files", body,
                            {"Content-Type": ctype, "X-CSRF-TOKEN": ta})
    check("upload demo.pdf -> 201", st == 201, resp.decode()[:60])
    file_id = json.loads(resp)["id"]

    storage = os.path.abspath(os.environ.get("SFS_STORAGE_ROOT", "./storage"))
    objects = []
    for root, _, names in os.walk(os.path.join(storage, "objects")):
        for n in names:
            objects.append(os.path.join(root, n))
    newest = max(objects, key=os.path.getmtime) if objects else None
    if newest:
        with open(newest, "rb") as f:
            blob = f.read()
        check("disk object exists", True, os.path.relpath(newest, storage))
        check("object is ciphertext (size + 28)",
              len(blob) == len(payload) + 28, f"{len(payload)} -> {len(blob)}")
        check("object has no plaintext marker", marker.encode() not in blob)
        check("object header is not %PDF", not blob.startswith(b"%PDF"))
    else:
        check("disk object exists", False, f"nothing under {storage}/objects")

    # 4) list + download
    st, body, _ = a.request("GET", "/api/files?page=0")
    items = json.loads(body).get("items", []) if st == 200 else []
    check("list shows the file", any(i.get("id") == file_id for i in items),
          f"total={len(items)}")

    st, dl, _ = a.request("GET", f"/api/files/{file_id}/content")
    check("owner downloads identical bytes", st == 200 and dl == payload,
          f"{len(dl)} bytes")

    # 5) B cannot download, unless granted
    st, body, _ = b.json("POST", "/api/auth/login",
                         {"username": user_b, "password": passwd}, tb)
    st, body, _ = b.request("GET", f"/api/files/{file_id}/content")
    check("B cannot read A's file (403)", st == 403, f"status={st}")

    st, body, _ = a.json("POST", f"/api/files/{file_id}/permissions",
                         {"granteeUsername": user_b, "permission": "DOWNLOAD"}, ta)
    check("A grants DOWNLOAD to B", st in (200, 201), f"status={st}")

    st, dl, _ = b.request("GET", f"/api/files/{file_id}/content")
    check("B can download after grant", st == 200 and dl == payload)

    # 6) owner grants are visible in B's list now
    st, body, _ = b.request("GET", "/api/files?page=0")
    b_items = json.loads(body).get("items", []) if st == 200 else []
    check("shared file appears in B's list",
          any(i.get("id") == file_id for i in b_items))

    # 7) audit (optional)
    if args.admin_user and args.admin_pass:
        adm = Client(args.base)
        tk = adm.csrf()
        st, body, _ = adm.json("POST", "/api/auth/login",
                               {"username": args.admin_user, "password": args.admin_pass}, tk)
        check("admin login", st == 200)
        st, body, _ = adm.request("GET", "/api/admin/audit-logs?page=0")
        total = json.loads(body).get("total") if st == 200 else None
        check("admin reads audit log", st == 200, f"total={total}")
        if st == 200:
            rows = json.loads(body).get("items", [])[:3]
            for r in rows:
                print("      ", r.get("action"), r.get("result"), r.get("actorName"))
    else:
        print("[SKIP] admin audit section (pass --admin-user/--admin-pass)")

    # 8) logout + replay
    a.json("POST", "/api/auth/logout", {}, ta)
    st, _, _ = a.request("GET", "/api/files")
    check("old session rejected after logout", st == 401, f"status={st}")

    failed = [n for n, ok in results if not ok]
    print()
    print(f"summary: {len(results) - len(failed)}/{len(results)} passed")
    if failed:
        print("failed:", ", ".join(failed))
    print(f"demo user: {user_a} / {passwd}")
    print("note: the uploaded demo object stays in storage/objects (ciphertext).")
    return 1 if failed else 0


if __name__ == "__main__":
    sys.exit(main())
