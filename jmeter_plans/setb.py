# -*- coding: utf-8 -*-
"""更新 gen.py 中 B 场景的固定 token 为指定用户的最新 token"""
import io
import json
import subprocess
import sys
import urllib.request

MYSQL = [r"D:\MySQL Server 8.0\bin\mysql.exe", "-uroot", "-p123456",
         "--default-character-set=utf8mb4", "smartfit_gym", "-N", "-e"]


def sql(q):
    return subprocess.run(MYSQL + [q], capture_output=True, text=True, encoding='utf-8').stdout.strip()


uname = sql("SELECT u.username FROM user u JOIN (SELECT member_id, COUNT(*) c FROM booking "
            "WHERE member_id IN (SELECT id FROM user WHERE username LIKE 'jmeter_%') "
            "GROUP BY member_id HAVING c=1 ORDER BY member_id DESC LIMIT 1) t ON t.member_id=u.id")
req = urllib.request.Request("http://localhost:8080/auth/login",
                             data=json.dumps({"username": uname, "password": "123456"}).encode(),
                             headers={"Content-Type": "application/json"})
tok = json.load(urllib.request.urlopen(req, timeout=15))["data"]["token"]

s = io.open('gen.py', encoding='utf-8').read()
import re
s = re.sub(r'tok = "[^"]*"', 'tok = "' + tok + '"', s, count=1)
io.open('gen.py', 'w', encoding='utf-8', newline='\n').write(s)
print("user:", uname, "token ok:", tok[:15] + "...")
