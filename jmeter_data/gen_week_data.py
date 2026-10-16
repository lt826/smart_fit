# -*- coding: utf-8 -*-
"""模拟系统运行一周的运营数据(重写版):
- 历史场次(过去1-14天,status=3,教练可见)+会员历史预约:COMPLETED/NOSHOW/CANCELLED
- 未来预约:教练课CONFIRMED/PENDING_AUDIT,场地包场CONFIRMED+court_no
- 账务:DEDUCT流水(余额/支付宝),取消REFUND退回,爽约credit_log-20;booked_count同步
"""
import random, subprocess, sys
from datetime import date, datetime, timedelta

MYSQL = r"D:\MySQL Server 8.0\bin\mysql.exe"
DB = "smartfit_gym"
random.seed(7)

def q(sql):
    r = subprocess.run([MYSQL, "-uroot", "-p123456", DB, "-N", "-B", "-e", sql],
                       capture_output=True, text=True, encoding="utf8", errors="replace")
    if r.returncode != 0:
        print("SQL FAIL:", sql[:90], r.stderr[:200]); sys.exit(1)
    return [line.split("\t") for line in r.stdout.strip().split("\n") if line]

coaches = [int(r[0]) for r in q(
    "SELECT c.user_id FROM coach c JOIN user u ON u.id=c.user_id WHERE u.status=1")]
members = {int(r[0]): float(r[1]) for r in q(
    "SELECT m.user_id, m.balance FROM member m JOIN user u ON u.id=m.user_id WHERE u.status=1")}
resources = [int(r[0]) for r in q("SELECT id FROM resource WHERE type IN ('group','pt') AND status=1")]
used_slot_keys = set(r[0] for r in q("SELECT CONCAT(resource_id,'|',start_time) FROM time_slot"))
used_coach_keys = set(r[0] for r in q(
    "SELECT CONCAT(coach_id,'|',start_time) FROM time_slot WHERE coach_id IS NOT NULL"))
used_codes = set(r[0] for r in q("SELECT checkin_code FROM booking WHERE checkin_code IS NOT NULL"))

future_coach = q("SELECT id, start_time, base_price FROM time_slot "
                 "WHERE start_time > NOW() AND status=0 AND coach_id IS NOT NULL AND booked_count=0")
future_venue = q("SELECT id, start_time, base_price, capacity FROM time_slot "
                 "WHERE start_time > NOW() AND status=0 AND coach_id IS NULL AND booked_count=0")

CANCEL_REASONS = ["临时有事，取消预约", "时间冲突，改约其他时段", "身体不适，休息一天", "加班来不了了"]

sqls = []
_seq = [100000]
_muse = {m: 0 for m in members}
_paid = {m: 0.0 for m in members}
_noshow_ppl = set(random.sample([m for m in members if m not in (4, 5)], 6))

def next_no():
    _seq[0] += 1
    return "WK%d" % _seq[0]

def next_code():
    while True:
        c = "%06d" % random.randint(100000, 999999)
        if c not in used_codes:
            used_codes.add(c)
            return c

def add_booking(mid, slot_ref, status, price, start, court=None, noshow=False, cancel=False):
    """slot_ref: 数字id 或 '@sid'(刚插入的历史场次)"""
    assert slot_ref is not None
    no = next_no()
    method = "BALANCE" if (random.random() < 0.6 and members[mid] - _paid[mid] >= price + 20) else "ALIPAY_SANDBOX"
    if method == "BALANCE":
        _paid[mid] += price
    order_dt = start - timedelta(days=random.randint(1, 3), hours=random.randint(0, 20))
    order_dt = order_dt.replace(microsecond=0)
    flag = "NULL" if status in ("COMPLETED", "NOSHOW", "CANCELLED") else "1"
    code = "'%s'" % next_code() if status != "CANCELLED" else "NULL"
    reason = "'%s'" % random.choice(CANCEL_REASONS) if cancel else "NULL"
    updated = (start + timedelta(minutes=random.randint(10, 40))) if status == "COMPLETED" else order_dt
    sqls.append(
        "INSERT INTO booking(booking_no, member_id, slot_id, court_no, status, active_flag, "
        "base_price_snapshot, discount, pay_amount, checkin_code, cancel_reason, created_at, updated_at) "
        "VALUES ('%s', %d, %s, %s, '%s', %s, %.2f, 1.00, %.2f, %s, %s, '%s', '%s');" %
        (no, mid, slot_ref, str(court) if court else "NULL", status, flag,
         price, price, code, reason, order_dt, updated))
    sqls.append(
        "INSERT INTO transaction(member_id, type, amount, balance_after, pay_method, status, created_at) "
        "VALUES (%d, 'DEDUCT', %.2f, 0, '%s', 1, '%s');" % (mid, price, method, order_dt))
    if cancel:
        sqls.append(
            "INSERT INTO transaction(member_id, type, amount, balance_after, pay_method, status, created_at) "
            "VALUES (%d, 'REFUND', %.2f, 0, 'BALANCE', 1, '%s');" %
            (mid, price, order_dt + timedelta(hours=random.randint(1, 5))))
    if noshow:
        sqls.append("UPDATE member SET credit_score = GREATEST(0, credit_score - 20) WHERE user_id=%d;" % mid)
        sqls.append(
            "INSERT INTO credit_log(member_id, `change`, reason, booking_id, created_at) "
            "SELECT %d, -20, '爽约扣分', id, '%s' FROM booking WHERE booking_no='%s';" %
            (mid, updated, no))
    return status != "CANCELLED"  # 是否占用名额

# ===== 1. 历史场次 + 历史预约 =====
for cid in coaches:
    for _ in range(random.randint(3, 6)):
        d = date.today() - timedelta(days=random.randint(1, 14))
        hh, mm = random.randint(10, 20), random.randint(0, 59)
        tstr = "%s %02d:%02d:00" % (d, hh, mm)
        rid = random.choice(resources)
        if "%d|%s" % (rid, tstr) in used_slot_keys or "%d|%s" % (cid, tstr) in used_coach_keys:
            continue
        used_slot_keys.add("%d|%s" % (rid, tstr))
        used_coach_keys.add("%d|%s" % (cid, tstr))
        price = random.choice([40, 50, 60, 80])
        cap = random.randint(6, 15)
        start = datetime.strptime(tstr, "%Y-%m-%d %H:%M:%S")
        sqls.append(
            "INSERT INTO time_slot(resource_id, coach_id, start_time, end_time, capacity, booked_count, "
            "version, base_price, min_level, status, coach_hidden) VALUES "
            "(%d, %d, '%s', DATE_ADD('%s', INTERVAL 45 MINUTE), %d, 0, 0, %.2f, 0, 3, 0);" %
            (rid, cid, tstr, tstr, cap, price))
        sqls.append("SET @sid = LAST_INSERT_ID();")
        avail = [m for m in members if _muse[m] < 5]
        random.shuffle(avail)
        occupy = 0
        for m in avail[:random.randint(2, cap)]:
            _muse[m] += 1
            roll = random.random()
            if m in _noshow_ppl and roll < 0.22:
                occ = add_booking(m, "@sid", "NOSHOW", price, start, noshow=True)
            elif roll < 0.90:
                occ = add_booking(m, "@sid", "COMPLETED", price, start)
            else:
                occ = add_booking(m, "@sid", "CANCELLED", price, start, cancel=True)
            occupy += 1 if occ else 0
        sqls.append("UPDATE time_slot SET booked_count=%d WHERE id=@sid;" % occupy)

# ===== 2. 未来教练课预约 =====
for row in future_coach:
    sid, st, price = int(row[0]), row[1], float(row[2])
    start = datetime.strptime(st, "%Y-%m-%d %H:%M:%S")
    avail = [m for m in members if _muse[m] < 8]
    random.shuffle(avail)
    occupy = 0
    for m in avail[:random.randint(2, 6)]:
        _muse[m] += 1
        status = "CONFIRMED" if random.random() < 0.7 else "PENDING_AUDIT"
        occ = add_booking(m, sid, status, price, start)
        occupy += 1 if occ else 0
    sqls.append("UPDATE time_slot SET booked_count=%d WHERE id=%d;" % (occupy, sid))

# ===== 3. 未来场地包场 =====
for row in random.sample(future_venue, min(25, len(future_venue))):
    sid, st, price, cap = int(row[0]), row[1], float(row[2]), int(row[3])
    avail = [m for m in members if _muse[m] < 8]
    if not avail:
        continue
    random.shuffle(avail)
    m = avail[0]
    _muse[m] += 1
    add_booking(m, sid, "CONFIRMED", price,
                datetime.strptime(st, "%Y-%m-%d %H:%M:%S"), court=random.randint(1, max(1, cap)))
    sqls.append("UPDATE time_slot SET booked_count=1 WHERE id=%d;" % sid)

# ===== 4. 余额回写 =====
for mid, spent in _paid.items():
    if spent > 0:
        sqls.append("UPDATE member SET balance = ROUND(balance - %.2f, 2) "
                    "WHERE user_id=%d AND balance >= %.2f;" % (spent, mid, spent))

stmts = [s for s in sqls if s]
with open(r"D:\Desktop\智练健身系统\jmeter_data\gen_week_data.sql", "w", encoding="utf8") as f:
    f.write(";\n".join(stmts) + ";")
print("statements:", len(stmts), "| members touched:", sum(1 for v in _muse.values() if v))
with open(r"D:\Desktop\智练健身系统\jmeter_data\gen_week_data.sql", "rb") as f:
    r = subprocess.run([MYSQL, "-uroot", "-p123456", DB, "--default-character-set=utf8mb4"],
                       stdin=f, capture_output=True)
err = r.stderr.decode("utf8", "replace")
print("mysql rc:", r.returncode, ("ERR: " + err[-600:]) if r.returncode else "OK")
