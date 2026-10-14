# -*- coding: utf-8 -*-
"""为全部教练生成历史评价数据:
1. 真实COMPLETED订单优先挂评价(李教练68/王教练12/周敏1)
2. 不足部分补造历史场次+隐藏订单(终态,member_hidden/coach_hidden=1,不污染演示列表)
3. 最后按review表聚合刷新coach.avg_score(十分制)+tier(>=8金牌)
"""
import random, subprocess, sys
from datetime import date, timedelta

MYSQL = r"D:\MySQL Server 8.0\bin\mysql.exe"
DB = "smartfit_gym"
random.seed(42)

def q(sql):
    r = subprocess.run([MYSQL, "-uroot", "-p123456", DB, "-N", "-B", "-e", sql],
                       capture_output=True, text=True, encoding="utf8", errors="replace")
    if r.returncode != 0:
        print("SQL FAIL:", sql[:80], r.stderr[:200]); sys.exit(1)
    return [line.split("\t") for line in r.stdout.strip().split("\n") if line]

# 教练: (id, 目标十分, 评价条数)
COACHES = [
    (25, 9.2, 14),  # 孙晓峰 金牌
    (20, 8.8, 12),  # 李婧   金牌
    (21, 8.3, 11),  # 张伟东 金牌
    (3,  7.8, 20),  # 李教练(有68真实单,多挂几条)
    (23, 7.6, 10),  # 陈静
    (19, 7.4, 11),  # 王强
    (22, 7.1, 10),  # 刘洋
    (2,  6.9, 12),  # 王教练(有12真实单)
    (26, 6.6, 9),   # 周敏
    (24, 6.4, 10),  # 赵国栋
    (28, 6.1, 9),   # 吴婷婷
    (27, 5.9, 9),   # 郑浩
]

GOOD = ["节奏适中，动作讲解很细，练完浑身舒展", "教练很负责，会一个个纠正姿势，好评",
        "音乐选得好，跟着跳完一节课大汗淋漓", "私教课针对性很强，两周就看到效果了",
        "拉伸环节特别舒服，缓解了久坐的腰酸", "动作示范标准，新手也能跟上",
        "减肥效果明显，已经推荐给同事", "纠正了我多年的深蹲姿势问题，值了",
        "产后恢复很需要这样的课，感谢教练", "体验课很好，已续费正式课",
        "强度拉满，练完第二天酸爽，太满足了", "环境不错，教练指导到位，会再约"]
MID = ["整体不错，就是人稍微多了点", "约的晚班，教练依然很有耐心",
       "课程安排合理，先热身后力量最后放松", "教练有点严肃但专业性没得说",
       "和预期差不多，中规中矩", "强度对我来说有点大，但坚持下来了",
       "第一次来，感觉还行，再观察几节课"]
BAD = ["一般般，没什么特别的", "时间有点赶，感觉没练尽兴",
       "和宣传不太一样，略有落差", "这节课不太适合我，可能不会再来",
       "教练兼顾不过来，指导少了点", "音乐声音太大，听不清口令"]

def pool_for(score):
    if score >= 5: return GOOD
    if score >= 3: return MID
    return BAD

WEIGHTS = {  # 按目标分段偏置星级
    "hi":  [0.01, 0.04, 0.12, 0.30, 0.53],
    "mid": [0.03, 0.10, 0.27, 0.36, 0.24],
    "lo":  [0.08, 0.20, 0.36, 0.24, 0.12],
}

def gen_scores(goal10, n):
    band = "hi" if goal10 >= 8 else ("mid" if goal10 >= 6.5 else "lo")
    need = round(goal10 / 2 * n)
    for _ in range(200):
        stars = random.choices([1, 2, 3, 4, 5], weights=WEIGHTS[band], k=n - 1)
        last = need - sum(stars)
        if 1 <= last <= 5:
            return stars + [last]
    return None

members = [r[0] for r in q("SELECT id FROM user WHERE role='member' ORDER BY id")]
resources = [r[0] for r in q("SELECT id FROM resource WHERE type IN ('group','pt') AND status=1 ORDER BY id")]
used_starts = set(r[0] for r in q(
    "SELECT CONCAT(coach_id,'|',start_time) FROM time_slot WHERE coach_id IS NOT NULL"))
used_res_starts = set(r[0] for r in q(
    "SELECT CONCAT(resource_id,'|',start_time) FROM time_slot"))
# 真实可评价订单池(按教练)
real = {}
for row in q("SELECT ts.coach_id, b.id, b.member_id, ts.resource_id FROM booking b "
             "JOIN time_slot ts ON ts.id=b.slot_id WHERE b.status='COMPLETED' AND ts.coach_id IS NOT NULL"):
    real.setdefault(row[0], []).append(row[1:])

sqls, member_use, seq = [], {}, 0
for cid, goal, n in COACHES:
    scores = gen_scores(goal, n)
    if not scores:
        print("score gen fail", cid); sys.exit(1)
    pool = list(real.get(cid, []))
    random.shuffle(pool)
    for i, star in enumerate(scores):
        member = min(members, key=lambda m: member_use.get(m, 0))
        member_use[member] = member_use.get(member, 0) + 1
        days_ago = random.randint(5, 35)
        created = f"DATE_SUB(NOW(), INTERVAL {days_ago} DAY)"
        if i < len(pool):  # 真实单挂评价
            bid, mid, rid = pool[i]
            if int(mid) == int(member):  # 真实单的会员固定
                pass
            sqls.append(
                "INSERT INTO review(booking_id, member_id, coach_id, resource_id, score, content, created_at) "
                "VALUES (%s, %s, %s, %s, %d, '%s', %s);" %
                (bid, mid, cid, rid, star,
                 random.choice(pool_for(star)).replace("'", ""), created))
        else:  # 补幽灵场次+隐藏订单
            for _ in range(80):
                rid = random.choice(resources)
                hh, mm = random.randint(10, 20), random.randint(0, 59)
                tstr = f"{date.today() - timedelta(days=days_ago)} {hh:02d}:{mm:02d}:00"
                key1, key2 = f"{cid}|{tstr}", f"{rid}|{tstr}"
                if key1 in used_starts or key2 in used_res_starts:
                    continue
                used_starts.add(key1)
                used_res_starts.add(key2)
                price = random.choice([40, 50, 60, 80])
                seq += 1
                sqls.append(
                    "INSERT INTO time_slot(resource_id, coach_id, start_time, end_time, capacity, booked_count, version, base_price, min_level, status, coach_hidden) "
                    "VALUES (%s, %s, '%s', DATE_ADD('%s', INTERVAL 45 MINUTE), 12, %d, 0, %d, 0, 3, 1);" %
                    (rid, cid, tstr, tstr, random.randint(2, 9), price))
                sqls.append(
                    "SET @slot_id = LAST_INSERT_ID();")
                sqls.append(
                    "INSERT INTO booking(booking_no, member_id, slot_id, status, active_flag, base_price_snapshot, discount, pay_amount, checkin_code, member_hidden, created_at, updated_at) "
                    "VALUES ('RV%d', %s, @slot_id, 'COMPLETED', NULL, %d, 1.00, %d, LPAD(FLOOR(RAND()*1000000), 6, '0'), 1, %s, DATE_ADD('%s', INTERVAL 30 MINUTE));" %
                    (seq, member, price, price, created, tstr))
                sqls.append(
                    "INSERT INTO review(booking_id, member_id, coach_id, resource_id, score, content, created_at) "
                    "VALUES (LAST_INSERT_ID(), %s, %s, %s, %d, '%s', %s);" %
                    (member, cid, rid, star, random.choice(pool_for(star)).replace("'", ""), created))
                break

sqls.append("UPDATE coach c SET avg_score = (SELECT ROUND(AVG(r.score)*2, 1) FROM review r WHERE r.coach_id = c.user_id), "
            "tier = IF((SELECT ROUND(AVG(r.score)*2, 1) FROM review r WHERE r.coach_id = c.user_id) >= 8, 1, 0);")

with open(r"D:\Desktop\智练健身系统\jmeter_data\gen_reviews.sql", "w", encoding="utf8") as f:
    f.write(";\n".join(sqls) + ";")
print("sql statements:", len(sqls))
import io
with open(r"D:\Desktop\智练健身系统\jmeter_data\gen_reviews.sql", "rb") as f:
    r = subprocess.run([MYSQL, "-uroot", "-p123456", DB, "--default-character-set=utf8mb4"],
                       stdin=f, capture_output=True)
print("mysql rc:", r.returncode, r.stderr.decode("utf8", "replace")[:300] if r.returncode else "")
