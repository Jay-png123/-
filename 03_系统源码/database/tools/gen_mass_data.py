# -*- coding: utf-8 -*-
"""生成大规模虚构学校演示数据（默认 1000 学生，配套历史请假申请）。

输出：seed_mass_v1.sql（自包含角色/假别/规则/作息 + 组织/账号/课表/宿舍/申请）。
全部为虚构数据，禁止写入真实学生信息；默认口令 12345678，仅本地演示。

与 gen_mid_data.py / gen_scale_data.py 的区别：
  - 对齐当前 schema_demo_v1.sql（org_major、dorm_room(area/floor_no) 等 V1-V13 字段）；
  - 既准备可走真实流程的组织/账号/课表/宿舍，也回填一批覆盖多状态的历史申请，
    供统计页（KPI/环图/排名/热力图/待办）与审计页演示。

原因密文：优先读取 deployment/.demo-key（Base64 32 字节）做 AES-256-GCM 真实加密，
使演示详情页能正常显示原因；若密钥或加密库缺失，退化为占位密文（后端读取兜底为 null，不报错）。
"""
import io
import os
import random
import datetime

# ----------------------------- 可调规模参数 -----------------------------
STUDENTS = 1000          # 学生总数
PER_CLASS = 30           # 每班人数
REQUESTS = 1500          # 历史申请条数（人均 1.5 条左右）
SEED = 20261214

# ----------------------------- 路径定位 -----------------------------
HERE = os.path.dirname(os.path.abspath(__file__))
DB_DIR = os.path.dirname(HERE)                 # database/
SRC_DIR = os.path.dirname(DB_DIR)              # 03_系统源码/
DEPLOY_DIR = os.path.join(SRC_DIR, "deployment")
OUT = os.path.join(DB_DIR, "seed_mass_v1.sql")
KEY_FILE = os.path.join(DEPLOY_DIR, ".demo-key")

HASH = "$2a$10$V/4UZmPsuONun0XLDe0X8.9UHK1mjF7f0SHqY1HRdu4IfyRzvu6r2"  # 12345678
NOW = "2020-01-01 00:00:00"
KEY_VERSION = "DEMO_AES_256_GCM_V1"

random.seed(SEED)

# ----------------------------- 字典 -----------------------------
# 角色：(role_id, code, name) —— 与 seed_demo_v1.sql 保持一致
ROLES = [
    (1,  "STUDENT",        "学生"),
    (2,  "COUNSELOR",      "辅导员"),
    (3,  "COLLEGE_LEADER", "学院分管领导"),
    (4,  "DEAN",           "院长"),
    (5,  "PARTY_COMMITTEE","党政联席会"),
    (6,  "ADMIN",          "系统管理员"),
    (7,  "TEACHER",        "任课教师"),
    (8,  "DORM",           "查寝人员"),
    (9,  "ATTENDANCE",     "考勤人员"),
    (10, "MANAGER",        "学院管理人员"),
]

# 学院：(id, 名称)
COLLEGES = [(1, "信息工程学院"), (2, "外国语学院")]

# 专业：(id, college_id, code, 名称)
MAJORS = [
    (1, 1, "SE",  "软件工程"),
    (2, 1, "IOT", "物联网工程"),
    (3, 2, "EN",  "英语"),
    (4, 2, "BE",  "商务英语"),
]

SURNAMES = "陈林黄张李王吴刘蔡杨许郑谢郭洪邱曾廖赖徐周叶苏庄江吕何罗高萧潘朱简钟彭游詹胡施沈余卢梁赵方金戴"
GIVEN = ["伟", "芳", "娜", "敏", "静", "丽", "强", "磊", "洋", "艳", "勇", "军", "杰", "娟", "涛",
         "明", "超", "秀英", "霞", "平", "刚", "桂英", "文", "辉", "建国", "雪", "梅", "琳", "晨", "宇"]

# 假别：(id, code, 名称, 需附件)
LEAVE_TYPES = [
    (1, "SICK",        "病假", 1),
    (2, "PERSONAL",    "事假", 0),
    (3, "PUBLIC",      "公假", 0),
    (4, "LEAVE_OTHER", "其他", 0),
]

REASON_BY_TYPE = {
    1: "感冒发热，身体不适，需居家休息观察，诊断证明见附件。",
    2: "家中有事，需回家处理相关事务，已与班委说明。",
    3: "参加学校统一组织的学科竞赛集训与集体活动。",
    4: "办理个人证件及相关手续，特向学院申请请假。",
}
DEST_BY_TYPE = {1: "家中", 2: "家中", 3: "校竞赛中心", 4: "政务大厅"}

# 审批规则（自然日区间路由）—— 与 seed_demo_v1.sql 一致
RULES = [
    (1, 1, None,  0, 1,  3, 1, "APPROVAL",             2, None, 1, 1, 1),
    (2, 1, None,  3, 0,  7, 1, "APPROVAL",             3, None, 1, 1, 1),
    (3, 1, None,  7, 0, 14, 1, "APPROVAL",             4, None, 1, 1, 1),
    (4, 1, None, 14, 0, 42, 1, "APPROVAL",             5, None, 1, 1, 1),
    (5, 1, None, 42, 0, None,0, "SUSPENSION_REFERRAL", None, "SUSPENSION_PROCESS", 1, 0, 1),
]

# 作息时间：(节次, 起, 止, 标签)
SECTIONS = [
    (1,  "08:20:00", "09:05:00", "第1节"), (2,  "09:15:00", "10:00:00", "第2节"),
    (3,  "10:20:00", "11:05:00", "第3节"), (4,  "11:15:00", "12:00:00", "第4节"),
    (5,  "14:30:00", "15:15:00", "第5节"), (6,  "15:25:00", "16:10:00", "第6节"),
    (7,  "16:30:00", "17:15:00", "第7节"), (8,  "17:25:00", "18:10:00", "第8节"),
    (9,  "19:00:00", "19:45:00", "第9节"), (10, "19:55:00", "20:40:00", "第10节"),
    (11, "20:50:00", "21:35:00", "第11节"),
]

COURSE_POOL = [
    ("SE101", "软件工程"), ("WEB101", "WEB程序设计"), ("ML101", "机器学习"),
]

# ----------------------------- 加密初始化 -----------------------------
_cipher = None
if os.path.exists(KEY_FILE):
    try:
        import base64
        from cryptography.hazmat.primitives.ciphers.aead import AESGCM
        _key_bytes = base64.b64decode(open(KEY_FILE, "r", encoding="utf-8").read().strip())
        if len(_key_bytes) == 32:
            _cipher = AESGCM(_key_bytes)
    except Exception as e:
        print(f"[warn] 原因加密不可用，使用占位密文：{e}")
        _cipher = None


def encrypt_reason(rid, rev_no, plaintext):
    """返回 (ciphertext_hex, nonce_hex)；无可用密钥时返回占位零字节。"""
    if _cipher is None:
        return "00", "000000000000000000000000"
    nonce = os.urandom(12)
    aad = f"requestId:{rid}:revisionNo:{rev_no}".encode("utf-8")
    ct = _cipher.encrypt(nonce, plaintext.encode("utf-8"), aad)
    return ct.hex(), nonce.hex()


# ----------------------------- 组织与账号分配 -----------------------------
N_CLASSES = (STUDENTS + PER_CLASS - 1) // PER_CLASS

# 班级：(id, college_id, major_id, grade, name)
# 班级名必须唯一：按 (专业, 年级) 单独编号，避免出现两个同名“软件工程2402班”。
# org_class 没有班级编码列，页面只能靠名称区分，所以唯一性只能在这里保证。
classes = []
_seq_by_major_grade = {}
for c in range(1, N_CLASSES + 1):
    college = 1 if c <= (N_CLASSES // 2) else 2
    major_candidates = [m for m in MAJORS if m[1] == college]
    major = major_candidates[(c - 1) % len(major_candidates)]
    grade = str(2022 + (c % 3))
    key = (major[0], grade)
    _seq_by_major_grade[key] = _seq_by_major_grade.get(key, 0) + 1
    name = f"{major[3]}{grade[2:]}{_seq_by_major_grade[key]:02d}班"
    classes.append((c, college, major[0], grade, name))

COLLEGE_NAME = {c[0]: c[1] for c in COLLEGES}

# 学生 id 1..STUDENTS
student_ids = list(range(1, STUDENTS + 1))
student_class = {sid: classes[i // PER_CLASS][0] for i, sid in enumerate(student_ids)}
student_name = {}

# 教职工 id 段
uid = STUDENTS + 1
counselor_ids = list(range(uid, uid + N_CLASSES)); uid += N_CLASSES
leader_ids = list(range(uid, uid + 2));            uid += 2
dean_ids = list(range(uid, uid + 2));              uid += 2
committee_id = uid;                                uid += 1
admin_id = uid;                                     uid += 1
teacher_ids = list(range(uid, uid + 6));            uid += 6
dorm_ids = list(range(uid, uid + 2));             uid += 2
attendance_ids = list(range(uid, uid + 2));        uid += 2
manager_ids = list(range(uid, uid + 2));          uid += 2

college_leader = {1: leader_ids[0], 2: leader_ids[1]}
college_dean = {1: dean_ids[0], 2: dean_ids[1]}
college_teachers = {1: teacher_ids[0:3], 2: teacher_ids[3:6]}

# ----------------------------- 写 SQL -----------------------------
out = io.open(OUT, "w", encoding="utf-8", newline="\n")
w = out.write


def esc(s):
    return str(s).replace("'", "''")


def batch(prefix, rows, size=2000):
    for i in range(0, len(rows), size):
        chunk = rows[i:i + size]
        w(prefix)
        w(",\n".join(chunk))
        w(";\n")


w("-- =============================================================\n")
w("-- 大规模虚构学校演示数据（自动生成，禁止手工编辑）\n")
w(f"-- 学生 {STUDENTS} / 班级 {N_CLASSES} / 申请 {REQUESTS}；全部虚构，默认口令 12345678\n")
w("-- =============================================================\n")
w("USE leave_approval_demo_v1;\n")
w("SET NAMES utf8mb4;\nSET autocommit=0;\nSET unique_checks=0;\nSET foreign_key_checks=0;\n\n")

for t in ("student_course", "course", "student_dorm", "dorm_room", "user_building_scope",
          "user_college_scope", "user_class_scope", "sys_user_role", "approval_step",
          "leave_request_revision", "leave_request", "return_record_event", "return_record",
          "audit_log", "org_class", "org_major", "org_college", "sys_user"):
    w(f"DELETE FROM {t};\n")
w("\n")

# ---------- 角色字典 ----------
w("-- 角色字典\n")
w("INSERT INTO sys_role (id, role_code, role_name, enabled) VALUES\n")
w(",\n".join([f"({r[0]}, '{r[1]}', '{r[2]}', 1)" for r in ROLES]))
w(";\n\n")

# ---------- 学院 / 专业 / 班级 ----------
w("INSERT INTO org_college (id, name, enabled) VALUES\n")
w(",\n".join([f"({c[0]}, '{esc(c[1])}', 1)" for c in COLLEGES]))
w(";\n\n")

w("INSERT INTO org_major (id, college_id, major_code, name, enabled) VALUES\n")
w(",\n".join([f"({m[0]}, {m[1]}, '{m[2]}', '{esc(m[3])}', 1)" for m in MAJORS]))
w(";\n\n")

w("INSERT INTO org_class (id, college_id, major_id, grade, name, enabled) VALUES\n")
w(",\n".join([f"({c[0]}, {c[1]}, {c[2]}, '{c[3]}', '{esc(c[4])}', 1)" for c in classes]))
w(";\n\n")

# ---------- 用户 ----------
user_rows = []
for sid in student_ids:
    sno = f"2024{sid:06d}"
    name = random.choice(SURNAMES) + random.choice(GIVEN)
    student_name[sid] = name
    user_rows.append(f"({sid}, '{sno}', '{HASH}', '{esc(name)}', '{sno}', 1)")
for i, cid in enumerate(counselor_ids):
    name = random.choice(SURNAMES) + random.choice(GIVEN)
    user_rows.append(f"({cid}, 'counselor{i+1}', '{HASH}', '{esc(name)}', NULL, 1)")
for i, lid in enumerate(leader_ids):
    name = random.choice(SURNAMES) + random.choice(GIVEN)
    user_rows.append(f"({lid}, 'leader{i+1}', '{HASH}', '{esc(name)}', NULL, 1)")
for i, did in enumerate(dean_ids):
    name = random.choice(SURNAMES) + random.choice(GIVEN)
    user_rows.append(f"({did}, 'dean{i+1}', '{HASH}', '{esc(name)}', NULL, 1)")
user_rows.append(f"({committee_id}, 'committee1', '{HASH}', '党政联席会', NULL, 1)")
user_rows.append(f"({admin_id}, 'admin1', '{HASH}', '系统管理员', NULL, 1)")
for i, tid in enumerate(teacher_ids):
    name = random.choice(SURNAMES) + random.choice(GIVEN)
    user_rows.append(f"({tid}, 'teacher{i+1}', '{HASH}', '{esc(name)}', NULL, 1)")
for i, did in enumerate(dorm_ids):
    name = random.choice(SURNAMES) + random.choice(GIVEN)
    user_rows.append(f"({did}, 'dorm{i+1}', '{HASH}', '{esc(name)}', NULL, 1)")
for i, aid in enumerate(attendance_ids):
    name = random.choice(SURNAMES) + random.choice(GIVEN)
    user_rows.append(f"({aid}, 'attendance{i+1}', '{HASH}', '{esc(name)}', NULL, 1)")
for i, mid in enumerate(manager_ids):
    name = random.choice(SURNAMES) + random.choice(GIVEN)
    user_rows.append(f"({mid}, 'manager{i+1}', '{HASH}', '{esc(name)}', NULL, 1)")

w("-- 账号（默认口令 12345678，仅演示）\n")
batch("INSERT INTO sys_user (id, username, password_hash, real_name, student_no, enabled) VALUES\n", user_rows, 3000)

# ---------- 角色授予（sys_user_role.id = user_id，便于范围表引用）----------
role_rows = []
for sid in student_ids:
    role_rows.append(f"({sid}, {sid}, 1, '{NOW}')")
for cid in counselor_ids:
    role_rows.append(f"({cid}, {cid}, 2, '{NOW}')")
for lid in leader_ids:
    role_rows.append(f"({lid}, {lid}, 3, '{NOW}')")
for did in dean_ids:
    role_rows.append(f"({did}, {did}, 4, '{NOW}')")
role_rows.append(f"({committee_id}, {committee_id}, 5, '{NOW}')")
role_rows.append(f"({admin_id}, {admin_id}, 6, '{NOW}')")
for tid in teacher_ids:
    role_rows.append(f"({tid}, {tid}, 7, '{NOW}')")
for did in dorm_ids:
    role_rows.append(f"({did}, {did}, 8, '{NOW}')")
for aid in attendance_ids:
    role_rows.append(f"({aid}, {aid}, 9, '{NOW}')")
for mid in manager_ids:
    role_rows.append(f"({mid}, {mid}, 10, '{NOW}')")
w("\nINSERT INTO sys_user_role (id, user_id, role_id, effective_from) VALUES\n")
w(",\n".join(role_rows))
w(";\n\n")

# ---------- 班级范围 ----------
class_scope = []
for sid in student_ids:
    class_scope.append(f"({sid}, {student_class[sid]}, '{NOW}')")
for i, cid in enumerate(counselor_ids):
    class_scope.append(f"({cid}, {i + 1}, '{NOW}')")
for aid in attendance_ids:
    college = 1 if aid == attendance_ids[0] else 2
    for c in classes:
        if c[1] == college:
            class_scope.append(f"({aid}, {c[0]}, '{NOW}')")
w("INSERT INTO user_class_scope (user_role_id, class_id, effective_from) VALUES\n")
w(",\n".join(class_scope))
w(";\n\n")

# ---------- 学院范围 ----------
college_scope = []
for lid in leader_ids:
    college_scope.append(f"({lid}, {1 if lid == leader_ids[0] else 2}, '{NOW}')")
for did in dean_ids:
    college_scope.append(f"({did}, {1 if did == dean_ids[0] else 2}, '{NOW}')")
college_scope.append(f"({committee_id}, 1, '{NOW}')")
college_scope.append(f"({committee_id}, 2, '{NOW}')")
college_scope.append(f"({admin_id}, 1, '{NOW}')")
college_scope.append(f"({admin_id}, 2, '{NOW}')")
for mid in manager_ids:
    college_scope.append(f"({mid}, {1 if mid == manager_ids[0] else 2}, '{NOW}')")
w("INSERT INTO user_college_scope (user_role_id, college_id, effective_from) VALUES\n")
w(",\n".join(college_scope))
w(";\n\n")

# ---------- 楼栋范围（查寝）----------
building_scope = [f"({did}, '{10 + i}号楼', '{NOW}')" for i, did in enumerate(dorm_ids)]
w("INSERT INTO user_building_scope (user_role_id, building, effective_from) VALUES\n")
w(",\n".join(building_scope))
w(";\n\n")

# ---------- 假别 ----------
w("INSERT INTO leave_type (id, code, name, need_attachment, enabled, sort_no) VALUES\n")
w(",\n".join([f"({t[0]}, '{t[1]}', '{esc(t[2])}', {t[3]}, 1, {t[0]})" for t in LEAVE_TYPES]))
w(";\n\n")

# ---------- 审批规则 ----------
w("INSERT INTO approval_rule\n")
w("(id, rule_set_version, leave_type_id, min_days, min_inclusive, max_days, max_inclusive,\n")
w(" route_kind, approver_role_id, target_process_code, visible_reason, visible_attachment, enabled, effective_from)\n")
w("VALUES\n")
rule_rows_sql = []
def num(v):
    return "NULL" if v is None else str(v)
def code(v):
    return "NULL" if v is None else f"'{v}'"
for r in RULES:
    rule_rows_sql.append(
        f"({r[0]}, {r[1]}, {num(r[2])}, {r[3]}, {r[4]}, {num(r[5])}, {r[6]}, "
        f"'{r[7]}', {num(r[8])}, {code(r[9])}, {r[10]}, {r[11]}, {r[12]}, '{NOW}')")
w(",\n".join(rule_rows_sql))
w(";\n\n")

# ---------- 作息时间 ----------
w("INSERT INTO academic_section (period_no, start_time, end_time, label) VALUES\n")
w(",\n".join([f"({s[0]}, '{s[1]}', '{s[2]}', '{esc(s[3])}')" for s in SECTIONS]))
w(";\n\n")

# ---------- 课程：每班 3 门 ----------
# 同一教师的 (星期, 起始节) 必须唯一，否则“我的课程”会对同一门课反复报“时段冲突”。
# 每个教师从固定节次池里顺序取槽位：5 天 × 5 个起始节 = 25 个槽位，足够每名教师承担全部课程。
SLOT_POOL = [(wd, sp) for wd in (1, 2, 3, 4, 5) for sp in (1, 3, 5, 7, 9)]
courses = []
course_id = 1
teacher_slots = {t: [] for t in teacher_ids}
teacher_load = {t: 0 for t in teacher_ids}
for c in classes:
    cid, college = c[0], c[1]
    # 按现有课程数最少的教师分配，保证 6 名教师工作量接近
    teacher = min(college_teachers[college], key=lambda t: teacher_load[t])
    teacher_load[teacher] += 1
    for ci, (code, name) in enumerate(COURSE_POOL):
        weekday, start_p = SLOT_POOL[len(teacher_slots[teacher]) % len(SLOT_POOL)]
        teacher_slots[teacher].append((weekday, start_p))
        end_p = start_p + 1
        code_full = f"{code[:2]}{cid}{ci+1}"
        courses.append((course_id, code_full, name, cid, teacher, weekday, start_p, end_p,
                        f"朝阳{100 + course_id % 300}"))
        course_id += 1
w("INSERT INTO course (id, code, name, class_id, teacher_id, weekday, start_period, end_period,\n")
w(" classroom, start_week, end_week, parity, enabled) VALUES\n")
w(",\n".join([f"({c[0]}, '{c[1]}', '{esc(c[2])}', {c[3]}, {c[4]}, {c[5]}, {c[6]}, {c[7]}, "
              f"'{c[8]}', 1, 18, 'ALL', 1)" for c in courses]))
w(";\n\n")

# ---------- 选课：学生选本班 3 门 ----------
courses_by_class = {}
for c in courses:
    courses_by_class.setdefault(c[3], []).append(c[0])
enroll = []
for sid in student_ids:
    for cid in courses_by_class[student_class[sid]]:
        enroll.append((sid, cid))
w("INSERT INTO student_course (id, student_id, course_id) VALUES\n")
w(",\n".join([f"({i+1}, {e[0]}, {e[1]})" for i, e in enumerate(enroll)]))
w(";\n\n")

# ---------- 宿舍 ----------
buildings = {1: [("A区", "10栋", 1), ("A区", "11栋", 2)],
             2: [("B区", "12栋", 1), ("B区", "13栋", 2)]}
rooms = []
room_id = 1
for college, blist in buildings.items():
    for area, building, floor in blist:
        for n in range(1, 44):  # 每栋 43 间，容量 6 → 每栋 258 人；每学院 2 栋 516 个床位，覆盖 510 名学生
            rooms.append((room_id, area, building, floor, f"{floor}{n:02d}", 6))
            room_id += 1
w("INSERT INTO dorm_room (id, area, building, floor_no, room_no, capacity, enabled) VALUES\n")
w(",\n".join([f"({r[0]}, '{r[1]}', '{r[2]}', {r[3]}, '{r[4]}', {r[5]}, 1)" for r in rooms]))
w(";\n\n")

rooms_by_college = {1: [r[0] for r in rooms if r[2].startswith("10") or r[2].startswith("11")],
                    2: [r[0] for r in rooms if r[2].startswith("12") or r[2].startswith("13")]}
occupancy = {}
dorm_rows = []
did = 1
for sid in student_ids:
    college = next(c[1] for c in classes if c[0] == student_class[sid])
    candidates = rooms_by_college[college]
    # 先找还有空床位的房间；都满时放到当前最空的房间，避免出现“12 人住 6 人间”
    room = next((r for r in candidates if occupancy.get(r, 0) < 6), None)
    if room is None:
        room = min(candidates, key=lambda r: occupancy.get(r, 0))
    occupancy[room] = occupancy.get(room, 0) + 1
    dorm_rows.append(f"({did}, {sid}, {room})")
    did += 1
w("INSERT INTO student_dorm (id, student_id, room_id) VALUES\n")
w(",\n".join(dorm_rows))
w(";\n\n")

# ---------- 历史申请 ----------
STATUS_POOL = (["APPROVED"] * 28 + ["ON_LEAVE"] * 6 + ["COMPLETED"] * 24 + ["PENDING"] * 16 +
               ["REJECTED"] * 10 + ["RETURNED"] * 7 + ["REFERRED"] * 3 + ["ARCHIVED"] * 6)
DURATIONS = [1, 2, 3, 5, 7, 10, 14, 20, 30, 45]
PERIOD_SLOTS = ["MORNING", "AFTERNOON", "EVENING"]

ROLE_RULE = {2: 1, 3: 2, 4: 3, 5: 4}
ROLE_CODE = {2: "COUNSELOR", 3: "COLLEGE_LEADER", 4: "DEAN", 5: "PARTY_COMMITTEE"}


def chain_roles(days):
    if days <= 3:
        return [2]
    if days <= 7:
        return [2, 3]
    if days <= 14:
        return [2, 3, 4]
    if days <= 42:
        return [2, 3, 4, 5]
    return [2, 3, 4, 5]


req_rows, rev_rows, step_rows, return_rows, audit_rows, notice_rows = [], [], [], [], [], []
for rid in range(1, REQUESTS + 1):
    sid = student_ids[(rid * 7) % STUDENTS]
    cls = next(c for c in classes if c[0] == student_class[sid])
    college_id = cls[1]
    college_name = COLLEGE_NAME[college_id]
    class_id = cls[0]
    class_name = cls[4]
    status = STATUS_POOL[rid % len(STATUS_POOL)]
    type_id = random.choice([1, 2, 3, 4])
    days = random.choice(DURATIONS)
    reason = REASON_BY_TYPE[type_id]
    destination = DEST_BY_TYPE[type_id]

    submit = datetime.datetime(2026, 10, 15) + datetime.timedelta(
        days=random.randint(0, 59), hours=random.randint(8, 18), minutes=random.randint(0, 59))

    if status in ("COMPLETED", "REJECTED", "RETURNED", "ARCHIVED", "REFERRED"):
        # 终态记录必须整体落在“现在”之前：否则会出现“已返校”却处理时间在未来的时间线矛盾
        submit = datetime.datetime(2026, 9, 1) + datetime.timedelta(
            days=random.randint(0, 40), hours=random.randint(8, 18), minutes=random.randint(0, 59))
        start = submit + datetime.timedelta(days=random.randint(0, 1))
        end = start + datetime.timedelta(days=days)
    elif status == "ON_LEAVE":
        start = datetime.datetime(2026, 12, 10, 8, 0) + datetime.timedelta(days=random.randint(0, 4))
        end = start + datetime.timedelta(days=days)
    elif status == "APPROVED":
        # 已批准但尚未开始（待开始）：开始时间在未来，状态保持 APPROVED
        start = datetime.datetime(2026, 12, 18, 8, 0) + datetime.timedelta(days=random.randint(0, 20))
        end = start + datetime.timedelta(days=days)
    else:  # PENDING
        start = datetime.datetime(2026, 12, 16, 8, 0) + datetime.timedelta(days=random.randint(0, 10))
        end = start + datetime.timedelta(days=days)

    period_count = max(1, round(days * random.choice([2, 3, 4])))
    course_names = "、".join(c[1] for c in COURSE_POOL[:2])
    off_campus = "NO" if random.random() < 0.15 else "YES"
    period_slot = random.choice(PERIOD_SLOTS)
    sno = f"2024{sid:06d}"

    ct_hex, nonce_hex = encrypt_reason(rid, 1, reason)
    submit_s = submit.strftime("%Y-%m-%d %H:%M:%S")
    start_s = start.strftime("%Y-%m-%d %H:%M:%S")
    end_s = end.strftime("%Y-%m-%d %H:%M:%S")

    # 审批步骤：先算整条链，再决定“当前停在哪一级”
    roles = chain_roles(days)
    # PENDING 默认停在第 1 级；其中一部分故意推进到第 2/3/4 级，
    # 这样学院领导、院长、党政联席会的本级待办也有真实数据可验证（否则上级永远为 0）。
    advance = 0
    if status == "PENDING" and len(roles) > 1 and random.random() < 0.45:
        advance = random.randint(1, len(roles) - 1)
    if status == "PENDING":
        current_step_no = advance + 1
    elif status in ("REJECTED", "RETURNED"):
        current_step_no = 1
    else:
        current_step_no = len(roles)

    req_rows.append(
        f"({rid},'LV2026{rid:06d}',{sid},1,'{status}',1,{current_step_no},"
        f"'{submit_s}','{submit_s}')")

    rev_rows.append(
        f"({rid},{rid},1,'{esc(student_name[sid])}','{sno}','{college_id}','{esc(college_name)}',"
        f"'{class_id}','{esc(class_name)}',{type_id},'{LEAVE_TYPES[type_id-1][1]}','{esc(LEAVE_TYPES[type_id-1][2])}',"
        f"'{start_s}','{end_s}','{start.date()}','{period_slot}','{off_campus}','{start_s}','{end_s}','{esc(destination)}',"
        f"{days},'NATURAL_DAY_INCLUSIVE_V1',{period_count},0,'{esc(course_names)}',"
        f"UNHEX('{ct_hex}'),UNHEX('{nonce_hex}'),'{KEY_VERSION}',{sid},'{submit_s}','{submit_s}')")

    # 审批步骤
    roles = chain_roles(days)
    if status == "PENDING":
        # 与真实提交一致：把整条链的节点一次性建好；前 advance 级已通过，当前停在 advance+1 级。
        steps = [(role, None, None) for role in roles]
        for i in range(advance):
            steps[i] = (roles[i], "APPROVE", "同意。")
    elif status == "REJECTED":
        steps = [(roles[0], "REJECT", "事由佐证不足，予以驳回。")]
    elif status == "RETURNED":
        steps = [(roles[0], "RETURN", "材料不完整，退回补充后重新提交。")]
    else:
        steps = [(r, "APPROVE", "同意。") for r in roles]

    for step_no, (role, action, comment) in enumerate(steps, start=1):
        if role == 2:
            assignee = counselor_ids[class_id - 1]
        elif role == 3:
            assignee = college_leader[college_id]
        elif role == 4:
            assignee = college_dean[college_id]
        else:
            assignee = committee_id
        action_sql = "NULL" if action is None else f"'{action}'"
        comment_sql = "NULL" if comment is None else f"'{esc(comment)}'"
        acted_at = "NULL"
        if action is not None:
            acted = submit + datetime.timedelta(hours=step_no, minutes=random.randint(0, 30))
            acted_at = f"'{acted.strftime('%Y-%m-%d %H:%M:%S')}'"
        step_rows.append(
            f"({rid},{rid},1,{step_no},{ROLE_RULE[role]},1,{role},'{ROLE_CODE[role]}',{assignee},"
            f"{action_sql},{comment_sql},1,1,'{submit_s}',{acted_at})")

    # 销假记录：COMPLETED 配一条
    if status == "COMPLETED":
        rep = end
        actual = end - datetime.timedelta(hours=random.randint(0, 2))
        return_rows.append(
            f"({rid},'COMPLETED','STUDENT_AND_COUNSELOR','{rep.strftime('%Y-%m-%d %H:%M:%S')}',{sid},"
            f"'{rep.strftime('%Y-%m-%d %H:%M:%S')}','{actual.strftime('%Y-%m-%d %H:%M:%S')}','RETURNED',"
            f"{counselor_ids[class_id-1]},'{(rep+datetime.timedelta(hours=1)).strftime('%Y-%m-%d %H:%M:%S')}',"
            f"'已按期返校。','核验通过。',{sid},0,'{submit_s}','{submit_s}')")

    audit_rows.append(
        f"({sid},'STUDENT','LEAVE_SUBMIT','LEAVE_REQUEST',{rid},'SUCCESS','{{\"note\":\"提交请假申请\"}}','{submit_s}')")

    # 站内通知：给已进入后段的申请补一条真实通知，避免“通知页永远空白”。
    # sid <= 10 的账号固定有通知，便于用固定演示账号讲通知链路。
    if rid % 7 == 0 or sid <= 10:
        if status in ("APPROVED", "ON_LEAVE"):
            ntype, ntitle = "LEAVE_APPROVE", "请假申请已通过"
            ncontent = f"你的请假申请 LV2026{rid:06d} 已审批通过，请按批准时段出行并按时返校。"
        elif status == "COMPLETED":
            ntype, ntitle = "CHECKIN_COMPLETED", "销假已完成"
            ncontent = f"请假单 LV2026{rid:06d} 已完成销假核验。"
        elif status == "ARCHIVED":
            ntype, ntitle = "LEAVE_ARCHIVE", "请假已归档"
            ncontent = f"请假单 LV2026{rid:06d} 已归档，可在“我的请假”中查看。"
        elif status == "REJECTED":
            ntype, ntitle = "LEAVE_REJECT", "请假申请被驳回"
            ncontent = f"请假单 LV2026{rid:06d} 未通过审批，请查看审批意见。"
        else:
            ntype, ntitle = "LEAVE_SUBMIT", "请假申请已提交"
            ncontent = f"请假单 LV2026{rid:06d} 已提交，等待审批。"
        notice_rows.append(
            f"({sid},'{ntype}','{esc(ntitle)}','{esc(ncontent)}','LEAVE_REQUEST',{rid},"
            f"'LEAVE{rid}_{ntype}',NULL,'{submit_s}')")

w("-- 请假申请主记录\n")
batch("INSERT INTO leave_request (id, request_no, student_id, current_revision_no, status, current_round_no, "
      "current_step_no, created_at, updated_at) VALUES\n", req_rows, 2000)
w("-- 申请版本快照\n")
batch("INSERT INTO leave_request_revision (id, request_id, revision_no, student_name_snapshot, student_no_snapshot, "
      "college_id_snapshot, college_name_snapshot, class_id_snapshot, class_name_snapshot, leave_type_id, "
      "leave_type_code_snapshot, leave_type_name_snapshot, start_time, end_time, leave_date, period_slot, "
      "off_campus, departure_time, planned_return_time, destination, duration_days, duration_policy_version, "
      "period_count, schedule_missing, leave_courses, reason_ciphertext, reason_nonce, reason_key_version, "
      "submitted_by, submitted_at, created_at) VALUES\n", rev_rows, 1000)
w("-- 审批步骤\n")
batch("INSERT INTO approval_step (request_id, revision_id, round_no, step_no, rule_id, rule_set_version, "
      "approver_role_id, approver_role_code_snapshot, assigned_user_id, action, comment, visible_reason, "
      "visible_attachment, assigned_at, acted_at) VALUES\n", step_rows, 2000)
w("-- 销假记录\n")
batch("INSERT INTO return_record (request_id, status, verification_mode, student_reported_return_time, "
      "student_confirmed_by, student_confirmed_at, actual_return_time, verification_result, counselor_id, "
      "counselor_verified_at, student_note, counselor_note, created_by, version, created_at, updated_at) VALUES\n",
      return_rows, 2000)
w("-- 审计日志\n")
batch("INSERT INTO audit_log (operator_id, operator_role_code, action_code, target_type, target_id, result, "
      "detail_json, occurred_at) VALUES\n", audit_rows, 2000)
w("-- 站内通知\n")
batch("INSERT INTO notification (recipient_id, notice_type, notice_title, notice_content, related_type, "
      "related_id, dedup_key, read_at, created_at) VALUES\n", notice_rows, 1000)

w("\nCOMMIT;\n")
out.close()

staff = (len(counselor_ids) + len(leader_ids) + len(dean_ids) + 1 + 1 +
         len(teacher_ids) + len(dorm_ids) + len(attendance_ids) + len(manager_ids))
print(f"generated: {OUT}")
print(f"students={STUDENTS} classes={N_CLASSES} staff={staff}")
print(f"courses={len(courses)} rooms={len(rooms)} requests={len(req_rows)} steps={len(step_rows)} "
      f"returns={len(return_rows)} audits={len(audit_rows)}")
print(f"reason encryption: {'AES-256-GCM real' if _cipher is not None else 'placeholder (backend fallback to null)'}")
