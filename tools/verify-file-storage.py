#!/usr/bin/env python3
# -*- coding: utf-8 -*-
"""
批次 6 文件存储策略验证：报告包存储、上传白名单、文件头校验、存储运维接口。
用法：先启动本地服务（H2 临时库），再跑本脚本：
  python3 tools/verify-file-storage.py http://127.0.0.1:8086
（可选环境变量 PM_ATTACH_ROOT 指向实例附件根，PM_MANAGE_PWD 管理密码）
  java -jar pm-boot/target/pm-server.jar --server.port=18183 \
    --spring.datasource.url="jdbc:h2:file:/tmp/pmdb-test;MODE=MySQL;..." \
    --app.attachment-root=/tmp/pm-attachments ...
"""
import json
import os
import sys
import urllib.request
import urllib.error

BASE = sys.argv[1] if len(sys.argv) > 1 else os.environ.get("PM_API", "http://127.0.0.1:18183")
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

# 报告保存请求体里会随 PUT 回传的字段（其余如 items / itemsText / extraItems 不传则后端保持原值）
SAVE_FIELDS = ("sysCode", "tplCode", "titlePrefix", "reportYear", "reportMonth", "version",
               "seq", "devNo", "devName", "devModel", "devLoc", "careTime", "owner",
               "vendor", "worker", "materials", "testRun", "remark", "archiveDept",
               "archiveDate", "archiver", "reviewer", "oppo", "oppoReviewer",
               "reviewDate", "photoPages", "workId", "itemId", "eqpId")


def save_body(detail, **over):
    body = {k: detail[k] for k in SAVE_FIELDS if detail.get(k) is not None}
    body.update(over)
    return body


def download(path, token):
    req = urllib.request.Request(BASE + path, headers={"Authorization": "Bearer " + token})
    try:
        resp = opener.open(req)
        return resp.status, resp.read()
    except urllib.error.HTTPError as e:
        return e.code, e.read()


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
    purl = (r.get("data") or [{}])[0].get("url", "")
    check("照片带 url", r.get("code") == 0
          and purl.startswith(f"/api/maintenance/reports/{rid}/bundle/files/")
          and purl.endswith("/photo-01-01.png"), purl)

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

    # 10. A9-1：旧 version 改年月遇 1009 冲突，库与磁盘文件都停在旧年月
    d0 = api("GET", f"/api/maintenance/reports/{rid}", token).get("data", {})
    v0, bp0, m0 = d0.get("version"), d0.get("bundlePath", ""), d0.get("reportMonth")
    phs0 = api("GET", f"/api/maintenance/reports/{rid}/bundle/photos", token).get("data", [])
    fp0 = phs0[0].get("filePath", "") if phs0 else ""
    # 先正常保存一次抬高 version，模拟「别人先保存了」
    r_bump = api("PUT", f"/api/maintenance/reports/{rid}", token, save_body(d0, remark="A9 抬高版本"))
    d1 = api("GET", f"/api/maintenance/reports/{rid}", token).get("data", {})
    v1 = d1.get("version")
    # 用旧 version 改年月 → 1009
    r_conf = api("PUT", f"/api/maintenance/reports/{rid}", token,
                 save_body(d1, reportMonth=8, version=v0))
    d2 = api("GET", f"/api/maintenance/reports/{rid}", token).get("data", {})
    phs2 = api("GET", f"/api/maintenance/reports/{rid}/bundle/photos", token).get("data", [])
    fp2 = phs2[0].get("filePath", "") if phs2 else ""
    st_old, buf_old = download(f"/api/maintenance/reports/{rid}/bundle/files/photo-01-01.png", token)
    root = os.environ.get("PM_ATTACH_ROOT")
    dirname = bp0.rsplit("/", 1)[-1]
    old_disk_ok = True
    if root and dirname:
        old_disk_ok = (os.path.isfile(os.path.join(root, bp0, "photo-01-01.png"))
                       and not os.path.exists(os.path.join(root, "maintenance/report/2026/08", dirname)))
    ok_a9_1 = (r_bump.get("code") == 0 and v1 != v0
               and r_conf.get("code") == 1009
               and d2.get("reportMonth") == m0 == 3 and d2.get("version") == v1
               and d2.get("bundlePath") == bp0 and bp0.startswith("maintenance/report/2026/03/")
               and fp2 == fp0 and fp0.startswith("maintenance/report/2026/03/")
               and st_old == 200 and buf_old == PNG and old_disk_ok)
    check("A9 改年月遇 1009 冲突库与文件不搬", ok_a9_1,
          f"bump={r_bump}, conflict={r_conf}, month={d2.get('reportMonth')}, version={d2.get('version')}, "
          f"bp={d2.get('bundlePath')}, fp={fp2}, dl={st_old}, disk={old_disk_ok}")

    # 11. A9-2：正确 version 改年月，报告包整体搬到新目录且新路径可下载
    r_ok = api("PUT", f"/api/maintenance/reports/{rid}", token,
               save_body(d2, reportMonth=8, version=v1))
    d3 = api("GET", f"/api/maintenance/reports/{rid}", token).get("data", {})
    phs3 = api("GET", f"/api/maintenance/reports/{rid}/bundle/photos", token).get("data", [])
    fp3 = phs3[0].get("filePath", "") if phs3 else ""
    bp3 = d3.get("bundlePath", "")
    st_new, buf_new = download(f"/api/maintenance/reports/{rid}/bundle/files/photo-01-01.png", token)
    new_disk_ok = True
    if root and dirname:
        new_disk_ok = (os.path.isfile(os.path.join(root, bp3, "photo-01-01.png"))
                       and not os.path.exists(os.path.join(root, bp0)))
    ok_a9_2 = (r_ok.get("code") == 0 and d3.get("reportMonth") == 8
               and bp3.startswith("maintenance/report/2026/08/") and bp3 != bp0
               and fp3.startswith("maintenance/report/2026/08/") and fp3.endswith("photo-01-01.png")
               and st_new == 200 and buf_new == PNG and new_disk_ok)
    check("A9 正常改年月报告包搬到新目录", ok_a9_2,
          f"put={r_ok}, month={d3.get('reportMonth')}, bp={bp3}, fp={fp3}, dl={st_new}, disk={new_disk_ok}")

    # 清理：删除本次验证报告（需管理密码）
    try:
        mp = os.environ.get("PM_MANAGE_PWD", "Manage@123")
        api("POST", "/api/system/manage-auth/verify", token, {"password": mp})
        r_del = api("DELETE", f"/api/maintenance/reports/{rid}", token)
        print("  清理验证报告：", r_del.get("code"))
    except Exception as e:  # noqa: BLE001
        print("  清理验证报告失败（忽略）：", e)

    print(f"\n结果：{PASS} 通过 / {FAIL} 失败")
    if FAILED:
        print("失败项：", FAILED)
        raise SystemExit(1)


if __name__ == "__main__":
    main()
