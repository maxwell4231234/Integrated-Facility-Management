#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
批次 6 文件存储策略验证：报告包存储、上传白名单、文件头校验、存储运维接口。
用法：先启动本地服务（H2 临时库），再跑本脚本。
  java -jar pm-boot/target/pm-server.jar --server.port=18183 \
    --spring.datasource.url="jdbc:h2:file:/tmp/pmdb-test;MODE=MySQL;..." \
    --app.attachment-root=/tmp/pm-attachments ...
"""
import json
import urllib.request
import urllib.error

BASE = "http://127.0.0.1:18183"
opener = urllib.request.build_opener(urllib.request.ProxyHandler({}))

PASS = 0
FAIL = 0
FAILED = []


def check(name, cond, detail=""):
    global PASS, FAIL
    if cond:
        PASS += 1
        print(f"  ✓ {name}")
    else:
        FAIL += 1
        FAILED.append(name)
        print(f"  ✗ {name}  {detail}")


def login():
    req = urllib.request.Request(BASE + "/api/system/auth/login",
                                 data=json.dumps({"username": "admin", "password": "Admin@123"}).encode(),
                                 headers={"Content-Type": "application/json"})
    return json.load(opener.open(req))["data"]["token"]


def api(method, path, token, body=None, form=None):
    headers = {"Authorization": "Bearer " + token}
    data = None
    if body is not None:
        headers["Content-Type"] = "application/json"
        data = json.dumps(body).encode()
    req = urllib.request.Request(BASE + path, data=data, headers=headers, method=method)
    if form is not None:
        req = urllib.request.Request(BASE + path, data=form, headers=form[1], method=method)
    try:
        return json.load(opener.open(req))
    except urllib.error.HTTPError as e:
        return {"code": e.code, "message": e.read().decode()}


def multipart(field, filename, content, ctype):
    b = "----wb"
    body = (f"--{b}\r\nContent-Disposition: form-data; name=\"{field}\"; "
            f"filename=\"{filename}\"\r\nContent-Type: {ctype}\r\n\r\n").encode() + content \
           + (f"\r\n--{b}--\r\n").encode()
    return body, {"Authorization": "", "Content-Type": f"multipart/form-data; boundary={b}"}


PNG = bytes.fromhex("89504e470d0a1a0a0000000d49484452000000010000000108060000001f15c489"
                    "0000000a49444154789c6360000100000500010d0a2db40000000049454e44ae426082")


def main():
    token = login()
    print("登录 admin")

    # 1. 创建报告
    r = api("POST", "/api/maintenance/reports", token,
            {"sysCode": "elevator", "tplCode": "halfMonth", "titlePrefix": "验证",
             "reportYear": 2026, "reportMonth": 3, "status": "DRAFT",
             "devNo": "EL-001", "devName": "1号电梯", "worker": "张三"})
    rid = r.get("data")
    check("创建报告返回 id", r.get("code") == 0 and rid, str(r))

    # 2. 上传照片
    body, headers = multipart("file", "test.png", PNG, "image/png")
    headers["Authorization"] = "Bearer " + token
    req = urllib.request.Request(BASE + f"/api/maintenance/reports/{rid}/bundle/photos?pageNo=0&slotNo=0",
                                 data=body, headers=headers)
    r = json.load(opener.open(req))
    check("上传照片成功", r.get("code") == 0, str(r))
    fp = r.get("data", {}).get("filePath", "")
    check("目录按年月组织", fp.startswith("maintenance/report/2026/03/"), fp)
    check("目录含报告 id 与设备号", f"R{rid}_EL-001" in fp, fp)
    check("文件名为 photo-01-01", "photo-01-01.png" in fp, fp)

    # 3. 照片列表
    r = api("GET", f"/api/maintenance/reports/{rid}/bundle/photos", token)
    check("照片列表 1 条", r.get("code") == 0 and len(r.get("data", [])) == 1, str(r))
    check("照片带 url", r.get("data", [{}])[0].get("url", "").startswith("/maintenance/reports/"), str(r))

    # 4. 文件清单
    r = api("GET", f"/api/maintenance/reports/{rid}/bundle/files", token)
    check("文件清单含照片", r.get("code") == 0 and any(f.get("kind") == "photo" for f in r.get("data", [])), str(r))

    # 5. 白名单：.sh 被拒
    body, headers = multipart("file", "evil.sh", b"#!/bin/sh\necho hi\n", "application/octet-stream")
    headers["Authorization"] = "Bearer " + token
    req = urllib.request.Request(BASE + f"/api/maintenance/reports/{rid}/bundle/photos?pageNo=0&slotNo=1",
                                 data=body, headers=headers)
    try:
        r = json.load(opener.open(req))
        check("拒绝 .sh", r.get("code") == 1001, str(r))
    except urllib.error.HTTPError as e:
        check("拒绝 .sh", e.code in (400, 500) or "1001" in e.read().decode(), str(e))

    # 6. 文件头校验：shell 改名 png 被拒
    body, headers = multipart("file", "fake.png", b"#!/bin/sh\necho hack\n", "image/png")
    headers["Authorization"] = "Bearer " + token
    req = urllib.request.Request(BASE + f"/api/maintenance/reports/{rid}/bundle/photos?pageNo=0&slotNo=2",
                                 data=body, headers=headers)
    try:
        r = json.load(opener.open(req))
        check("拒绝伪造 png", r.get("code") == 1001, str(r))
    except urllib.error.HTTPError as e:
        check("拒绝伪造 png", True, "")

    # 7. 存储运维接口
    r = api("GET", "/api/system/storage/status", token)
    check("存储状态接口", r.get("code") == 0 and "attachments" in r.get("data", {}), str(r))
    check("含 GC 配置", "fileGcProtectDays" in r.get("data", {}), str(r))

    # 8. GC 试算
    r = api("GET", "/api/system/storage/gc/preview", token)
    check("GC 试算接口", r.get("code") == 0 and r.get("data", {}).get("dryRun") is True, str(r))
    check("报告包照片被保留", r.get("data", {}).get("orphan") == 0, str(r))

    # 9. 报告详情带 bundlePath
    r = api("GET", f"/api/maintenance/reports/{rid}", token)
    check("报告详情含 bundlePath", r.get("code") == 0 and r.get("data", {}).get("bundlePath"), str(r))

    print(f"\n结果：{PASS} 通过 / {FAIL} 失败")
    if FAILED:
        print("失败项：", FAILED)
        raise SystemExit(1)


if __name__ == "__main__":
    main()
