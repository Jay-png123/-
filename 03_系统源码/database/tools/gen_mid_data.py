# -*- coding: utf-8 -*-
"""生成中等规模虚构学校演示数据（2 学院 / 8 班 / 96 学生 / 全套角色）。

输出：seed_mid_v1.sql（自包含角色字典、假别、审批规则、作息时间 + 学校数据）。
全部为虚构数据，禁止写入真实学生信息；默认口令 12345678，仅本地演示。

与 gen_scale_data.py 的区别：本脚本不灌历史申请，只准备可走真实流程的组织、账号、
范围、课程、宿舍数据；请假申请由后端接口在流程验证时产生。
"""
import io
import os
import random

OUT = os.path.join(os.path.dirname(os.path.abspath(__file__)), "..", "seed_mid_v1.sql")
HASH = "$2a$10$V/4UZmPsuONun0XLDe0X8.9UHK1mjF7f0SHqY1HRdu4IfyRzvu6r2"  # 12345678
NOW = "2020-01-01 00:00:00"

random.seed(20261210)

COLLEGES = [(1, "信息工程学院"), (2, "外国语学院")]

# 班级：(id, college_id, grade, name)
CLASSES = [
    (1, 1, "2024", "软件工程2401班"),
    (2, 1, "2024", "软件工程2402班"),
    (3, 1, "2024", "软件工程2403班"),
    (4, 1, "2024", "软件工程2404班"),
    (5, 2, "2024", "英语2401班"),
    (6, 2, "2024", "英语2402班"),
    (7, 2, "2024", "英语2403班"),
    (8, 2, "2024", "英语2404班"),
]

STUDENTS_PER_CLASS = 12

SURNAMES = "陈林黄张李王吴刘蔡杨许郑谢郭洪邱曾廖赖徐周叶苏庄江吕何罗高萧潘朱简钟彭游詹胡施沈余卢梁赵方金戴"
GIVEN = ["伟", "芳", "娜", "敏", "静", "丽", "强", "磊", "洋", "艳", "勇", "军", "杰", "娟", "涛",
         "明", "超", "秀英", "霞", "平", "刚", "桂英", "文", "辉", "建国", "雪", "梅", "琳", "晨", "宇"]

# 角色字典：(role_id, code, name)
ROLES = [
    (1, "STUDENT", "学生"),
    (2, "COUNSELOR", "辅导员"),
    (3, "COLLEGE_LEADER", "学院分管领导"),
    (4, "DEAN", "院长"),
    (5, "PARTY_COMMITTEE", "党政联席会"),
    (6, "ADMIN", "系统管理员"),
    (7, "TEACHER", "任课教师"),
    (8, "DORM", "查寝人员"),
    (9, "ATTENDANCE", "考勤人员"),
    (10, "MANAGER", "学院管理人员"),
]

# 教职工：(user_id, username, real_name, role_id, [class_ids], [college_ids], [buildings])
STAFF = [
    (97,  "teacher1",     "李娜",   2,  [1, 2], [],       []),
    (98,  "teacher2",     "孙丽",   2,  [3, 4], [],       []),
    (99,  "teacher4",     "周洁",   2,  [5, 6], [],       []),
    (100, "teacher5",     "吴琼",   2,  [7, 8], [],       []),
    (101, "leader1",     "王建国", 3,  [],     [1],      []),
    (102, "leader2",     "黄志远", 3,  [],     [2],      []),
    (103, "dean1",       "赵敏",   4,  [],     [1],      []),
    (104, "dean2",       "林芳",   4,  [],     [2],      []),
    (105, "committee1",  "党政联席会", 5, [],   [1, 2],    []),
    (106, "teacher3",    "张启明", 7,  [],     [],        []),
    (107, "teacher6",    "许文博", 7,  [],     [],        []),
    (108, "dorm1",       "吴海燕", 8,  [],     [],        ["1号楼"]),
    (109, "dorm2",       "郑秋月", 8,  [],     [],        ["2号楼"]),
    (110, "attendance1", "刘洋",   9,  [1, 2], [],       []),
    (111, "attendance2", "马琳",   9,  [5, 6], [],       []),
    (112, "manager1",    "陈静",  10,  [],     [1],      []),
    (113, "manager2",    "何丽",  10,  [],     [2],      []),
    (114, "admin1",      "系统管理员", 6, [],    [1, 2],    []),
]

COURSE_NAMES = [
    ("SE101", "软件工程", 1, 2, "朝阳409"),
    ("WEB101", "WEB程序设计", 3, 4, "朝阳406"),
    ("ML101", "机器学习", 7, 8, "朝阳504"),
]

out = io.open(OUT, "w", encoding="utf-8", newline="\n")
w = out.write

w("-- =============================================================\n")
w("-- 中等规模虚构学校演示数据（自动生成，禁止手工编辑）\n")
w("-- 库名：leave_approval_demo_v1；全部虚构，默认口令 12345678\n")
w("-- =============================================================\n")
w("USE leave_approval_demo_v1;\n")
w("SET NAMES utf8mb4;\n\n")

# ---------- 角色字典 ----------
w("-- 角色字典\n")
w("INSERT INTO sys_role (id, role_code, role_name, enabled) VALUES\n")
w(",\n".join([f"({r[0]}, '{r[1]}', '{r[2]}', 1)" for r in ROLES]))
w(";\n\n")

# ---------- 学院 / 班级 ----------
w("INSERT INTO org_college (id, name, enabled) VALUES\n")
w(",\n".join([f"({c[0]}, '{c[1]}', 1)" for c in COLLEGES]))
w(";\n\n")

w("INSERT INTO org_class (id, college_id, grade, name, enabled) VALUES\n")
w(",\n".join([f"({c[0]}, {c[1]}, '{c[2]}', '{c[3]}', 1)" for c in CLASSES]))
w(";\n\n")

# ---------- 学生 ----------
student_rows = []
student_class = {}  # user_id -> class_id
# 演示账号：uid -> (学号, 班级id)；与现有 smoke/simulate 脚本登录名保持一致
demo_students = {1: ("2024001001", 1), 2: ("2024001002", 2), 3: ("2024002003", 3)}
slot = {c[0]: STUDENTS_PER_CLASS for c in CLASSES}
seq = 11001
uid = 1
for _ in range(len(CLASSES) * STUDENTS_PER_CLASS):
    if uid in demo_students:
        sno, cid = demo_students[uid]
    else:
        cid = next(c[0] for c in CLASSES if slot[c[0]] > 0)
        sno = f"20240{seq:05d}"
        seq += 1
    slot[cid] -= 1
    name = random.choice(SURNAMES) + random.choice(GIVEN)
    student_rows.append(f"({uid}, '{sno}', '{HASH}', '{name}', '{sno}', 1)")
    student_class[uid] = cid
    uid += 1
student_last = uid - 1

w("-- 学生账号（学号即登录账号）\n")
w("INSERT INTO sys_user (id, username, password_hash, real_name, student_no, enabled) VALUES\n")
w(",\n".join(student_rows))
w(";\n\n")

# 首次登录强制改密演示账号（沿用原种子：2024002003）
w("UPDATE sys_user SET must_change_password = 1 WHERE username = '2024002003';\n\n")

# ---------- 教职工 ----------
staff_rows = []
for s in STAFF:
    staff_rows.append(f"({s[0]}, '{s[1]}', '{HASH}', '{s[2]}', NULL, 1)")
w("INSERT INTO sys_user (id, username, password_hash, real_name, student_no, enabled) VALUES\n")
w(",\n".join(staff_rows))
w(";\n\n")

# ---------- 角色授予（sys_user_role.id = user_id，便于范围表引用）----------
role_rows = []
for sid, cid in student_class.items():
    role_rows.append(f"({sid}, {sid}, 1, '{NOW}')")
for s in STAFF:
    role_rows.append(f"({s[0]}, {s[0]}, {s[3]}, '{NOW}')")
w("INSERT INTO sys_user_role (id, user_id, role_id, effective_from) VALUES\n")
w(",\n".join(role_rows))
w(";\n\n")

# ---------- 班级范围：学生本人班级 + 辅导员/考勤所带班级 ----------
class_scope = []
for sid, cid in student_class.items():
    class_scope.append(f"({sid}, {cid}, '{NOW}')")
for s in STAFF:
    for cid in s[4]:
        class_scope.append(f"({s[0]}, {cid}, '{NOW}')")
w("INSERT INTO user_class_scope (user_role_id, class_id, effective_from) VALUES\n")
w(",\n".join(class_scope))
w(";\n\n")

# ---------- 学院范围 ----------
college_scope = []
for s in STAFF:
    for cid in s[5]:
        college_scope.append(f"({s[0]}, {cid}, '{NOW}')")
w("INSERT INTO user_college_scope (user_role_id, college_id, effective_from) VALUES\n")
w(",\n".join(college_scope))
w(";\n\n")

# ---------- 楼栋范围（查寝）----------
building_scope = []
for s in STAFF:
    for b in s[6]:
        building_scope.append(f"({s[0]}, '{b}', '{NOW}')")
w("INSERT INTO user_building_scope (user_role_id, building, effective_from) VALUES\n")
w(",\n".join(building_scope))
w(";\n\n")

# ---------- 假别 ----------
w("INSERT INTO leave_type (id, code, name, need_attachment, enabled, sort_no) VALUES\n")
w("(1, 'SICK', '病假', 1, 1, 1),\n")
w("(2, 'PERSONAL', '事假', 0, 1, 2),\n")
w("(3, 'PUBLIC', '公假', 0, 1, 3),\n")
w("(4, 'LEAVE_OTHER', '其他', 0, 1, 4);\n\n")

# ---------- 审批规则（自然日区间路由）----------
w("INSERT INTO approval_rule\n")
w("(id, rule_set_version, leave_type_id, min_days, min_inclusive, max_days, max_inclusive,\n")
w(" route_kind, approver_role_id, target_process_code, visible_reason, visible_attachment, enabled, effective_from)\n")
w("VALUES\n")
w("(1, 1, NULL,  0, 1,  3, 1, 'APPROVAL', 2, NULL, 1, 1, 1, '2020-01-01 00:00:00'),\n")
w("(2, 1, NULL,  3, 0,  7, 1, 'APPROVAL', 3, NULL, 1, 1, 1, '2020-01-01 00:00:00'),\n")
w("(3, 1, NULL,  7, 0, 14, 1, 'APPROVAL', 4, NULL, 1, 1, 1, '2020-01-01 00:00:00'),\n")
w("(4, 1, NULL, 14, 0, 42, 1, 'APPROVAL', 5, NULL, 1, 1, 1, '2020-01-01 00:00:00'),\n")
w("(5, 1, NULL, 42, 0, NULL, 0, 'SUSPENSION_REFERRAL', NULL, 'SUSPENSION_PROCESS', 1, 0, 1, '2020-01-01 00:00:00');\n\n")

# ---------- 作息时间 ----------
sections = [
    (1, "08:20:00", "09:05:00", "第1节"), (2, "09:15:00", "10:00:00", "第2节"),
    (3, "10:20:00", "11:05:00", "第3节"), (4, "11:15:00", "12:00:00", "第4节"),
    (5, "14:30:00", "15:15:00", "第5节"), (6, "15:25:00", "16:10:00", "第6节"),
    (7, "16:30:00", "17:15:00", "第7节"), (8, "17:25:00", "18:10:00", "第8节"),
    (9, "19:00:00", "19:45:00", "第9节"), (10, "19:55:00", "20:40:00", "第10节"),
    (11, "20:50:00", "21:35:00", "第11节"),
]
w("INSERT INTO academic_section (period_no, start_time, end_time, label) VALUES\n")
w(",\n".join([f"({s[0]}, '{s[1]}', '{s[2]}', '{s[3]}')" for s in sections]))
w(";\n\n")

# ---------- 课程：每班 3 门；班1-4 由 teacher3，班5-8 由 teacher6 ----------
courses = []
course_id = 1
teacher_by_college = {1: 106, 2: 107}
for cls in CLASSES:
    cid, college = cls[0], cls[1]
    teacher = teacher_by_college[college]
    for ci, (code, name, sp, ep, room) in enumerate(COURSE_NAMES):
        weekday = ci + 1
        code_full = f"{code[:2]}{cid}{ci+1}"
        courses.append((course_id, code_full, name, cid, teacher, weekday, sp, ep, room))
        course_id += 1
w("INSERT INTO course (id, code, name, class_id, teacher_id, weekday, start_period, end_period,\n")
w(" classroom, start_week, end_week, parity, enabled) VALUES\n")
w(",\n".join([f"({c[0]}, '{c[1]}', '{c[2]}', {c[3]}, {c[4]}, {c[5]}, {c[6]}, {c[7]}, '{c[8]}', 1, 18, 'ALL', 1)" for c in courses]))
w(";\n\n")

# 学生选课：选本班 3 门
enroll = []
for sid, cid in student_class.items():
    for c in courses:
        if c[3] == cid:
            enroll.append(f"({sid}, {c[0]})")
w("INSERT INTO student_course (student_id, course_id) VALUES\n")
w(",\n".join(enroll))
w(";\n\n")

# ---------- 宿舍：1号楼 101-108，2号楼 201-208，每间 6 人 ----------
rooms = []
rid = 1
for b in ["1号楼", "2号楼"]:
    for n in range(1, 9):
        rooms.append((rid, b, f"{n:03d}", 6))
        rid += 1
w("INSERT INTO dorm_room (id, building, room_no, capacity) VALUES\n")
w(",\n".join([f"({r[0]}, '{r[1]}', '{r[2]}', {r[3]})" for r in rooms]))
w(";\n\n")

# 学生住宿：班1-4 住 1号楼，班5-8 住 2号楼；每间 6 人，同班连续入住
rooms_by_building = {"1号楼": [r[0] for r in rooms if r[1] == "1号楼"],
                     "2号楼": [r[0] for r in rooms if r[1] == "2号楼"]}
cursor = {"1号楼": 0, "2号楼": 0}
occupancy = {}
dorm_rows = []
did = 1
for sid, cid in student_class.items():
    college = next(c[1] for c in CLASSES if c[0] == cid)
    building = "1号楼" if college == 1 else "2号楼"
    room = rooms_by_building[building][cursor[building]]
    if occupancy.get(room, 0) >= 6:
        cursor[building] += 1
        room = rooms_by_building[building][cursor[building]]
    occupancy[room] = occupancy.get(room, 0) + 1
    dorm_rows.append(f"({did}, {sid}, {room})")
    did += 1
w("INSERT INTO student_dorm (id, student_id, room_id) VALUES\n")
w(",\n".join(dorm_rows))
w(";\n\n")

out.close()
print(f"generated: {OUT}")
print(f"students={student_last}, staff={len(STAFF)}, classes={len(CLASSES)}, courses={len(courses)}")
