# -*- coding: utf-8 -*-
"""下载会员头像候选图到 uploads/,校验后生成 user.avatar 绑定 SQL"""
import json, os, uuid, subprocess, sys

ROOT = r"D:\Desktop\智练健身系统"
UPLOADS = os.path.join(ROOT, "smartfit_backend", "uploads")
BASE = "https://image-search-mcp-cn-beijing.oss-cn-beijing.aliyuncs.com/image-search-mcp/images-ppt/"
MYSQL = r"D:\MySQL Server 8.0\bin\mysql.exe"

cats = {
    "海边日落": ["c6f17422a62b.jpg", "486274e87f88.jpg", "23f1271c87be.jpg", "09d8e25e64d9.jpg", "7b91d86d4b1d.jpg", "e107d81d0968.jpg"],
    "猫咪": ["c841293eddd3.jpeg", "f29911c98445.jpg", "4512f189ba81.jpg", "9b4af8755f1f.jpg", "9913631e1163.jpg", "cc5e5af4d11d.jpg", "f4bbe2d7fd4c.jpg"],
    "狗狗": ["d9cadcd1f097.jpg", "5fbb9fbf4ee4.jpg", "10cf773da73c.jpg", "c41412b2641c.jpg", "a50204ef44a1.jpg", "484c2b236e50.jpg", "6a800f8a32e7.jpg"],
    "雪山湖泊": ["ef9a07a54134.jpg", "4543457ecfb4.jpg", "4ae6d4cdf0d0.jpg"],
    "城市夜景": ["3fb37ad39dd7.png", "323c9bf933b3.jpg", "5f6eb54c78e8.png", "289fea8b167e.jpg", "b26430656fa2.png", "be79b3a23f69.jpg"],
    "熊猫": ["5e3fb80cfa18.jpg", "9edcbe2343a1.jpg", "84cc237e5714.png", "9612b33af2a8.jpg", "61f05f742c2d.jpg", "0b7c10d4b7e2.jpg"],
    "星空": ["7d253dfd7ee1.jpeg", "2886ed8e815c.jpg", "fd5f3e26365b.png", "9f69694479b4.jpg"],
    "绿植": ["7070e2ead1ba.jpg", "04ba7c9ae49d.jpeg", "ea276978767b.jpeg", "6ddf053f8d28.jpg", "4c61f2464794.jpg"],
    "咖啡花卉": ["c431a888eaba.webp", "25ecd324eda4.jpg", "9d9c6a4a2e1e.jpg"],
    "地标": ["40673bfb10c4.jpg", "0bb42bbe09cf.jpg", "4e1eef8fe98b.jpeg", "e52bfe368e14.jpg", "5dfb556ca812.jpg", "8f8b8680712d.jpg", "738983cdc2f6.jpeg"],
}

MAGIC = {b"\xff\xd8\xff": "jpg", b"\x89PNG": "png", b"GIF8": "gif", b"RIFF": "webp"}

def sniff(path):
    with open(path, "rb") as f:
        head = f.read(12)
    for magic, kind in MAGIC.items():
        if head.startswith(magic):
            if kind == "webp" and head[8:12] != b"WEBP":
                return None
            return kind
    return None

ok = []          # (category, local_filename)
for cat, names in cats.items():
    for n in names:
        ext = os.path.splitext(n)[1].lower()
        local = uuid.uuid4().hex + ext
        tmp = os.path.join(UPLOADS, local)
        r = subprocess.run(["curl", "-s", "-L", "--max-time", "40", "-o", tmp, BASE + n],
                           capture_output=True)
        if r.returncode != 0 or not os.path.exists(tmp):
            print("DL FAIL", cat, n); continue
        size = os.path.getsize(tmp)
        kind = sniff(tmp)
        if size < 8000 or kind is None:
            print("BAD FILE", cat, n, size, kind); os.remove(tmp); continue
        # webp 统一存原名,前端 img 可直接显示
        ok.append((cat, local))
        print("OK", cat, local, size)

print("total ok:", len(ok))

# 拉取缺头像的会员 id
q = subprocess.run([MYSQL, "-uroot", "-p123456", "smartfit_gym", "-N", "-B", "-e",
                    "SELECT id FROM user WHERE role='member' AND (avatar IS NULL OR avatar='') ORDER BY id;"],
                   capture_output=True, text=True)
ids = [int(x) for x in q.stdout.replace("\r", "").split() if x.strip().isdigit()]
print("members needing avatar:", len(ids))

# 交错分配:同主题尽量分散到不同用户(轮转主题池)
from collections import deque
pools = {c: deque([f for cc, f in ok if cc == c]) for c in cats}
order = [c for c in cats if pools[c]]
assign = []
i = 0
while len(assign) < len(ids):
    cat = order[i % len(order)]
    if pools[cat]:
        assign.append((ids[len(assign)], pools[cat].popleft()))
    i += 1
    if all(not pools[c] for c in order):
        break

if len(assign) < len(ids):
    print("!! not enough images:", len(assign), "vs", len(ids)); sys.exit(1)

sql = "\n".join("UPDATE user SET avatar='/uploads/%s' WHERE id=%d;" % (f, uid) for uid, f in assign)
with open(os.path.join(ROOT, "jmeter_data", "bind_avatars.sql"), "w", encoding="utf-8") as f:
    f.write(sql)
print("sql written, bindings:", len(assign))
