# -*- coding: utf-8 -*-
"""未来一周演示数据(分阶段执行):
阶段1 模拟教练接受邀请→场次上架;阶段2 会员预约(教练课+场地);阶段3 满员候补
流水走ALIPAY_SANDBOX不动余额;通知不发;评价不造(未来课未上不可评)"""
import random, subprocess, sys
from datetime import datetime, timedelta

MYSQL = r"D:\MySQL Server 8.0\bin\mysql.exe"
DB = "smartfit_gym"
random.seed(19)

def q(sql):
    r = subprocess.run([MYSQL, "-uroot", "-p123456", DB, "-N", "-B", "-e", sql],
                       capture_output=True, text=True, encoding="utf8", errors="replace")
    if r.returncode != 0:
        print("SQL FAIL:", sql[:90], r.stderr[:200]); sys.exit(1)
    return [line.split("\t") for line in r.stdout.strip().split("\n") if line]

def run(sqls, label):
    with open(r"D:\Desktop\智练健身系统\jmeter_data\gen_future_%s.sql" % label, "w", encoding="utf8") as f:
        f.write(";\n".join(sqls) + ";")
    with open(r"D:\Desktop\智练健身系统\jmeter_data\gen_future_%s.sql" % label, "rb") as f:
        r = subprocess.run([MYSQL, "-uroot", "-p123456", DB, "--default-character-set=utf8mb4"],
                           stdin=f, capture_output=True)
    ok = r.returncode == 0
    print("[%s] rc=%d %s" % (label, r.returncode,
          r.stderr.decode("utf8", "replace")[-200:] if not ok else "OK"))
    return ok

def q1(sql):
    return q(sql)[0][0]

members = [r[0] for r in q(
    "SELECT m.user_id FROM member m JOIN user u ON u.id=m.user_id WHERE u.status=1")]
used_codes = set(r[0] for r in q("SELECT checkin_code FROM booking WHERE checkin_code IS NOT NULL"))
seq = [90000]
muse = {m: 0 for m in members}

def next_no():
    seq[0] += 1
    return "FW%d" % seq[0]

def next_code():
    while True:
        c = "%06d" % random.randint(100000, 999999)
        if c not in used_codes:
            used_codes.add(c)
            return c

# ===== 阶段1:接受邀请(60%) =====
pending = q("""SELECT id, resource_id, coach_id, start_time, end_time, capacity, base_price
FROM slot_invite WHERE status='PENDING' AND start_time > NOW() + INTERVAL 2 HOUR ORDER BY start_time""")
minlevel = {r[0]: r[1] for r in q("SELECT id, min_level FROM resource WHERE status=1")}
used_coach_keys = set(r[0] for r in q(
    "SELECT CONCAT(coach_id,'|',start_time) FROM time_slot WHERE coach_id IS NOT NULL AND status!=2 AND start_time > NOW() - INTERVAL 1 DAY"))
sqls, accepted = [], 0
for inv in pending:
    iid, rid, cid, st, et, cap, price = inv[0], inv[1], inv[2], inv[3], inv[4], int(inv[5]), float(inv[6])
    if random.random() >= 0.6:
        continue
    key = "%s|%s" % (cid, st)
    if key in used_coach_keys:
        continue
    used_coach_keys.add(key)
    sqls.append(
        "INSERT INTO time_slot(resource_id, coach_id, start_time, end_time, capacity, booked_count, "
        "version, base_price, min_level, status) VALUES (%s, %s, '%s', '%s', %d, 0, 0, %.2f, %s, 0);" %
        (rid, cid, st, et, cap, price, minlevel.get(rid, 0)))
    sqls.append("SET @sid = LAST_INSERT_ID();")
    sqls.append("UPDATE slot_invite SET status='ACCEPTED', responded_at=NOW() WHERE id=%s;" % iid)
    accepted += 1
if not run(sqls, "accept"):
    sys.exit(1)
print("接受邀请上架:", accepted)

# ===== 阶段2:会员预约 =====
future_coach = q("""SELECT ts.id, ts.start_time, ts.base_price, ts.capacity FROM time_slot ts
LEFT JOIN booking b ON b.slot_id=ts.id AND b.active_flag=1
WHERE ts.start_time > NOW() AND ts.start_time < NOW() + INTERVAL 7 DAY
AND ts.coach_id IS NOT NULL AND ts.status=0 AND b.id IS NULL""")
future_venue = q("""SELECT ts.id, ts.start_time, ts.base_price, ts.capacity FROM time_slot ts
LEFT JOIN booking b ON b.slot_id=ts.id AND b.active_flag=1
WHERE ts.start_time > NOW() + INTERVAL 1 DAY AND ts.coach_id IS NULL AND ts.status=0 AND b.id IS NULL
ORDER BY RAND() LIMIT 50""")
sqls, bk_coach, bk_venue, full_slots = [], 0, 0, []
for row in future_coach:
    sid, st, price, cap = int(row[0]), row[1], float(row[2]), int(row[3])
    avail = [m for m in members if muse[m] < 4]
    if not avail:
        break
    random.shuffle(avail)
    occupy = 0
    for m in avail[:random.randint(2, max(2, min(6, cap)))]:
        muse[m] += 1
        status = "CONFIRMED" if random.random() < 0.7 else "PENDING_AUDIT"
        order_dt = (datetime.now() - timedelta(hours=random.randint(1, 60))).replace(microsecond=0)
        sqls.append(
            "INSERT INTO booking(booking_no, member_id, slot_id, status, active_flag, base_price_snapshot, "
            "discount, pay_amount, checkin_code, created_at) VALUES ('%s', %s, %d, '%s', 1, %.2f, 1.00, %.2f, '%s', '%s');" %
            (next_no(), m, sid, status, price, price, next_code(), order_dt))
        sqls.append(
            "INSERT INTO transaction(member_id, type, amount, balance_after, pay_method, status, created_at) "
            "VALUES (%s, 'DEDUCT', %.2f, 0, 'ALIPAY_SANDBOX', 1, '%s');" % (m, price, order_dt))
        occupy += 1
        bk_coach += 1
    sqls.append("UPDATE time_slot SET booked_count=%d WHERE id=%d;" % (occupy, sid))
    if occupy >= cap:
        full_slots.append((sid, st))
for row in future_venue:
    sid, st, price, cap = int(row[0]), row[1], float(row[2]), int(row[3])
    avail = [m for m in members if muse[m] < 4]
    if not avail:
        break
    random.shuffle(avail)
    m = avail[0]
    muse[m] += 1
    order_dt = (datetime.now() - timedelta(hours=random.randint(1, 40))).replace(microsecond=0)
    sqls.append(
        "INSERT INTO booking(booking_no, member_id, slot_id, court_no, status, active_flag, base_price_snapshot, "
        "discount, pay_amount, checkin_code, created_at) VALUES ('%s', %s, %d, %d, 'CONFIRMED', 1, %.2f, 1.00, %.2f, '%s', '%s');" %
        (next_no(), m, sid, random.randint(1, max(1, cap)), price, price, next_code(), order_dt))
    sqls.append(
        "INSERT INTO transaction(member_id, type, amount, balance_after, pay_method, status, created_at) "
        "VALUES (%s, 'DEDUCT', %.2f, 0, 'ALIPAY_SANDBOX', 1, '%s');" % (m, price, order_dt))
    sqls.append("UPDATE time_slot SET booked_count=1 WHERE id=%d;" % sid)
    bk_venue += 1
if not run(sqls, "book"):
    sys.exit(1)
print("教练课预约:", bk_coach, "| 场地包场:", bk_venue, "| 满员场次:", len(full_slots))

# ===== 阶段3:满员候补 =====
sqls, wl = [], 0
for sid, st in full_slots[:5]:
    avail = [m for m in members if muse[m] < 5]
    random.shuffle(avail)
    for m in avail[:random.randint(2, 3)]:
        sqls.append("INSERT INTO waitlist(member_id, slot_id, status, created_at) VALUES (%s, %d, 'WAITING', NOW());" % (m, sid))
        wl += 1
run(sqls, "waitlist")
print("候补:", wl)

print("\n===== 最终核对 =====")
for row in q("""SELECT '未来7天教练课场次' k, COUNT(*) v FROM time_slot WHERE start_time>NOW() AND start_time<NOW()+INTERVAL 7 DAY AND coach_id IS NOT NULL AND status=0
UNION ALL SELECT '未来7天场地场次', COUNT(*) FROM time_slot WHERE start_time>NOW() AND start_time<NOW()+INTERVAL 7 DAY AND coach_id IS NULL AND status=0
UNION ALL SELECT '未来有效预约(确认+待审)', COUNT(*) FROM booking WHERE active_flag=1 AND status IN ('CONFIRMED','PENDING_AUDIT')
UNION ALL SELECT '其中待审核', COUNT(*) FROM booking WHERE status='PENDING_AUDIT' AND active_flag=1
UNION ALL SELECT '待响应邀请(教练端可见)', COUNT(*) FROM slot_invite WHERE status='PENDING'
UNION ALL SELECT '候补中', COUNT(*) FROM waitlist WHERE status='WAITING'"""):
    print(row[0], "=", row[1])
